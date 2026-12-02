package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.response.UploadedFileResponse;
import com.rehome.rehome.entity.enums.UploadFolder;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.service.FileStorageService;
import com.rehome.rehome.service.FileUploadService;
import com.rehome.rehome.service.ProductImageValidator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileUploadServiceImpl implements FileUploadService {

    private static final String PDF = "application/pdf";

    private static final Map<String, String> ALLOWED_TYPES = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            PDF, "pdf");

    private static final byte[] MAGIC_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] MAGIC_PNG =
            {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] MAGIC_PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final FileStorageService fileStorageService;
    private final ProductImageValidator productImageValidator;
    private final long maxFileSizeBytes;
    private final int maxFilesPerRequest;

    public FileUploadServiceImpl(
            FileStorageService fileStorageService,
            ProductImageValidator productImageValidator,
            @Value("${app.storage.max-file-size-bytes:10485760}") long maxFileSizeBytes,
            @Value("${app.storage.max-files-per-request:10}") int maxFilesPerRequest) {
        this.fileStorageService = fileStorageService;
        this.productImageValidator = productImageValidator;
        this.maxFileSizeBytes = maxFileSizeBytes;
        this.maxFilesPerRequest = maxFilesPerRequest;
    }

    @Override
    public UploadedFileResponse upload(MultipartFile file, UploadFolder folder) {
        return upload(file, folder, true);
    }

    @Override
    public UploadedFileResponse uploadWithoutProductImageValidation(MultipartFile file, UploadFolder folder) {
        return upload(file, folder, false);
    }

    private UploadedFileResponse upload(MultipartFile file, UploadFolder folder, boolean validateProductImage) {
        if (folder == null) {
            throw new AppException(ErrorCode.INVALID_UPLOAD_FOLDER);
        }
        byte[] content = read(file, folder);
        if (validateProductImage) validateProductImage(content, file, folder);
        return store(file, folder, content);
    }

    @Override
    public List<UploadedFileResponse> uploadAll(List<MultipartFile> files, UploadFolder folder) {
        return uploadAll(files, folder, true);
    }

    @Override
    public List<UploadedFileResponse> uploadAllWithoutProductImageValidation(
            List<MultipartFile> files, UploadFolder folder) {
        return uploadAll(files, folder, false);
    }

    private List<UploadedFileResponse> uploadAll(
            List<MultipartFile> files, UploadFolder folder, boolean validateProductImage) {
        if (folder == null) {
            throw new AppException(ErrorCode.INVALID_UPLOAD_FOLDER);
        }
        if (files == null || files.isEmpty()) {
            throw new AppException(ErrorCode.FILE_EMPTY);
        }
        if (files.size() > maxFilesPerRequest) {
            throw new AppException(ErrorCode.TOO_MANY_FILES);
        }

        List<byte[]> contents = new ArrayList<>(files.size());
        for (MultipartFile file : files) {
            contents.add(read(file, folder));
        }

        if (validateProductImage) {
            for (int i = 0; i < files.size(); i++) {
                try {
                    validateProductImage(contents.get(i), files.get(i), folder);
                } catch (AppException failure) {
                    throw new AppException(failure.getErrorCode(), Map.of("fileIndex", i));
                }
            }
        }

        List<UploadedFileResponse> uploaded = new ArrayList<>(files.size());
        for (int i = 0; i < files.size(); i++) {
            uploaded.add(store(files.get(i), folder, contents.get(i)));
        }
        return uploaded;
    }

    private byte[] read(MultipartFile file, UploadFolder folder) {
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.FILE_EMPTY);
        }
        if (file.getSize() > maxFileSizeBytes) {
            throw new AppException(ErrorCode.FILE_TOO_LARGE);
        }

        String contentType = normalizeContentType(file.getContentType());
        if (!ALLOWED_TYPES.containsKey(contentType)) {
            throw new AppException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
        if (PDF.equals(contentType) && !folder.isPdfAllowed()) {
            throw new AppException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
        }

        if (!matchesMagicBytes(content, contentType)) {
            throw new AppException(ErrorCode.FILE_CONTENT_MISMATCH);
        }
        return content;
    }

    private void validateProductImage(byte[] content, MultipartFile file, UploadFolder folder) {
        if (folder == UploadFolder.PRODUCTS) {
            productImageValidator.validate(content, normalizeContentType(file.getContentType()));
        }
    }

    private UploadedFileResponse store(MultipartFile file, UploadFolder folder, byte[] content) {
        String contentType = normalizeContentType(file.getContentType());
        String path = folder.getPath() + "/" + UUID.randomUUID() + "." + ALLOWED_TYPES.get(contentType);
        String url = fileStorageService.store(path, content, contentType);

        return UploadedFileResponse.builder()
                .url(url)
                .originalFileName(file.getOriginalFilename())
                .contentType(contentType)
                .sizeBytes(content.length)
                .build();
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int separator = contentType.indexOf(';');
        String base = separator < 0 ? contentType : contentType.substring(0, separator);
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private boolean matchesMagicBytes(byte[] content, String contentType) {
        return switch (contentType) {
            case "image/jpeg" -> startsWith(content, MAGIC_JPEG, 0);
            case "image/png" -> startsWith(content, MAGIC_PNG, 0);
            case "image/webp" -> startsWith(content, "RIFF".getBytes(StandardCharsets.US_ASCII), 0)
                    && startsWith(content, "WEBP".getBytes(StandardCharsets.US_ASCII), 8);
            case PDF -> startsWith(content, MAGIC_PDF, 0);
            default -> false;
        };
    }

    private boolean startsWith(byte[] content, byte[] magic, int offset) {
        if (content.length < offset + magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (content[offset + i] != magic[i]) {
                return false;
            }
        }
        return true;
    }
}
