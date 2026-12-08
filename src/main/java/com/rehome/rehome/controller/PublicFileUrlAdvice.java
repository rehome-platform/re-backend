package com.rehome.rehome.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.rehome.rehome.component.PublicFileUrls;
import com.rehome.rehome.dto.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.http.converter.json.AbstractJackson2HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

@RestControllerAdvice
@RequiredArgsConstructor
public class PublicFileUrlAdvice implements ResponseBodyAdvice<Object> {
    private final ObjectMapper mapper;
    private final PublicFileUrls urls;

    @Override
    public boolean supports(MethodParameter parameter, Class<? extends HttpMessageConverter<?>> converter) {
        return AbstractJackson2HttpMessageConverter.class.isAssignableFrom(converter);
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter parameter, MediaType type,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        if (!(body instanceof ApiResponse<?>)) return body;
        JsonNode tree;
        try {
            tree = mapper.valueToTree(body);
        } catch (IllegalArgumentException e) {
            // valueToTree gói mọi lỗi serialize (vd. LazyInitializationException khi DTO giữ collection lazy
            // của entity) vào IllegalArgumentException, mà GlobalExceptionHandler map IllegalArgumentException
            // thành 404 "không tìm thấy". Đổi sang HttpMessageNotWritableException để ra 500 như lỗi serialize
            // thường của MappingJackson2HttpMessageConverter.
            throw new HttpMessageNotWritableException("Không thể chuyển response sang JSON.",
                    e.getCause() != null ? e.getCause() : e);
        }
        rewrite(tree);
        return tree;
    }

    private void rewrite(JsonNode node) {
        if (node instanceof ObjectNode object) {
            object.properties().forEach(field -> {
                JsonNode value = field.getValue();
                if (value.isTextual()) object.set(field.getKey(), TextNode.valueOf(urls.resolve(value.textValue())));
                else rewrite(value);
            });
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                JsonNode value = array.get(i);
                if (value.isTextual()) array.set(i, TextNode.valueOf(urls.resolve(value.textValue())));
                else rewrite(value);
            }
        }
    }
}
