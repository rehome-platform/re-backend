package com.rehome.rehome.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class SeedFilesWebConfig implements WebMvcConfigurer {
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/files/seed/tryon/**").addResourceLocations("classpath:/seed/tryon/");
        registry.addResourceHandler("/files/seed/try-on/**").addResourceLocations("classpath:/seed/try-on/");
        // Legal files are intentionally excluded; their existing authenticated download API reads them.
    }
}
