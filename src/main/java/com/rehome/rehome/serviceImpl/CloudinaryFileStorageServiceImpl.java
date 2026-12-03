package com.rehome.rehome.serviceImpl;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.service.FileStorageService;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "cloudinary")
@RequiredArgsConstructor
public class CloudinaryFileStorageServiceImpl implements FileStorageService {

    private static final String DELIVERY_HOST = "res.cloudinary.com";
    private static final String WIKIMEDIA_UPLOAD_HOST = "upload.wikimedia.org";
    private static final int MAX_REMOTE_FILE_BYTES = 20 * 1024 * 1024;

    private final Cloudinary cloudinary;

    @Override
    public String store(String path, byte[] content, String contentType) {
        boolean image = contentType != null && contentType.startsWith("image/");

        String resourceType = image ? "image" : "raw";
        String publicId = image ? stripExtension(path) : path;

        try {
            Map<?, ?> result = cloudinary.uploader().upload(content, ObjectUtils.asMap(
                    "public_id", publicId,
                    "resource_type", resourceType,
                    "overwrite", true,
                    "invalidate", true));

            Object secureUrl = result.get("secure_url");
            if (secureUrl == null) {
                throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
            }
            return secureUrl.toString();
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
        }
    }

    @Override
    public boolean delete(String path, String contentType) {
        boolean image = contentType != null && contentType.startsWith("image/");

        try {
            Map<?, ?> result = cloudinary.uploader().destroy(
                    image ? stripExtension(path) : path,
                    ObjectUtils.asMap(
                            "resource_type", image ? "image" : "raw",
                            "invalidate", true));

            return "ok".equals(String.valueOf(result.get("result")));
        } catch (Exception e) {
            throw new AppException(ErrorCode.FILE_DELETE_FAILED);
        }
    }

    @Override
    public boolean deleteByUrl(String url, String contentType) {
        String path = pathFromUrl(url);
        if (path == null) {
            return false;
        }
        return delete(path, contentType);
    }

    @Override
    public Optional<byte[]> loadByUrl(String url) {
        var seed = com.rehome.rehome.util.SeedFiles.load(url);
        if (seed.isPresent()) return seed;
        URI uri = ownDeliveryUri(url);
        if (uri != null) return fetch(uri);

        URI wikimediaUri = wikimediaImageUri(url);
        return wikimediaUri == null ? Optional.empty() : fetch(wikimediaUri);
    }

    protected Optional<byte[]> fetch(URI uri) {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "ReHome/1.0 (product image retrieval)")
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response =
                    client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() == 404 || response.statusCode() == 403) {
                    return Optional.empty();
                }
                if (response.statusCode() != 200) {
                    throw new AppException(ErrorCode.FILE_READ_FAILED);
                }
                long contentLength = response.headers().firstValueAsLong("Content-Length").orElse(-1);
                if (contentLength > MAX_REMOTE_FILE_BYTES) {
                    throw new AppException(ErrorCode.FILE_TOO_LARGE);
                }
                byte[] content = body.readNBytes(MAX_REMOTE_FILE_BYTES + 1);
                if (content.length > MAX_REMOTE_FILE_BYTES) {
                    throw new AppException(ErrorCode.FILE_TOO_LARGE);
                }
                return Optional.of(content);
            }
        } catch (IOException e) {
            throw new AppException(ErrorCode.FILE_READ_FAILED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.FILE_READ_FAILED);
        }
    }

    private URI wikimediaImageUri(String url) {
        if (url == null) return null;
        try {
            URI uri = new URI(url);
            String path = uri.getPath();
            String lowerPath = path == null ? "" : path.toLowerCase(Locale.ROOT);
            boolean rasterImage = lowerPath.endsWith(".jpg") || lowerPath.endsWith(".jpeg")
                    || lowerPath.endsWith(".png") || lowerPath.endsWith(".webp");
            if (!"https".equals(uri.getScheme())
                    || !WIKIMEDIA_UPLOAD_HOST.equals(uri.getHost())
                    || (uri.getPort() != -1 && uri.getPort() != 443)
                    || uri.getUserInfo() != null
                    || uri.getFragment() != null
                    || uri.getQuery() != null
                    || path == null
                    || !path.startsWith("/wikipedia/commons/")
                    || !rasterImage) {
                return null;
            }
            return uri;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private URI ownDeliveryUri(String url) {
        if (url == null || pathFromUrl(url) == null) {
            return null;
        }

        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            return null;
        }
        if (!"https".equals(uri.getScheme()) || !DELIVERY_HOST.equals(uri.getHost())) {
            return null;
        }

        String cloudName = cloudinary.config == null ? null : cloudinary.config.cloudName;
        if (!StringUtils.hasText(cloudName)) {
            return null;
        }
        String path = uri.getPath() == null ? "" : uri.getPath();
        return path.startsWith("/" + cloudName + "/") ? uri : null;
    }

    private String pathFromUrl(String url) {
        if (url == null) {
            return null;
        }
        int uploadAt = url.indexOf("/upload/");
        if (uploadAt < 0) {
            return null;
        }
        String remainder = url.substring(uploadAt + "/upload/".length());
        int firstSlash = remainder.indexOf('/');
        if (firstSlash > 0) {
            String maybeVersion = remainder.substring(0, firstSlash);
            if (maybeVersion.length() > 1 && maybeVersion.charAt(0) == 'v'
                    && maybeVersion.substring(1).chars().allMatch(Character::isDigit)) {
                remainder = remainder.substring(firstSlash + 1);
            }
        }
        return remainder.isBlank() ? null : remainder;
    }

    private String stripExtension(String path) {
        int dot = path.lastIndexOf('.');
        int slash = path.lastIndexOf('/');
        return (dot > slash && dot > 0) ? path.substring(0, dot) : path;
    }
}
