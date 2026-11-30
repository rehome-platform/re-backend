package com.rehome.rehome.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
public class CreateProductRequest {

    @NotNull(message = "receiptId là bắt buộc.")
    private UUID receiptId;

    @NotBlank(message = "name là bắt buộc.")
    private String name;

    private UUID categoryId;
    private UUID brandId;

    @jakarta.validation.constraints.Size(max = 100)
    private String color;
    @jakarta.validation.constraints.Size(max = 10000)
    private String description;
    private String size;
    private List<String> photoUrls;
}
