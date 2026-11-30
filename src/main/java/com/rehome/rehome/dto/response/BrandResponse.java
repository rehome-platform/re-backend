package com.rehome.rehome.dto.response;

import com.rehome.rehome.entity.enums.CatalogStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BrandResponse {
    public String getOriginCountry() { return country; }
    public BrandResponse(UUID id, String name, CatalogStatus status) {
        this.id = id; this.name = name; this.status = status;
    }
    private UUID id;
    private String name;

    private String country;
    private CatalogStatus status;
}
