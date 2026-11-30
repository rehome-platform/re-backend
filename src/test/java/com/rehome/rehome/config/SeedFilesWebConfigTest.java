package com.rehome.rehome.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

class SeedFilesWebConfigTest {
    @Configuration @EnableWebMvc static class Web { }

    @Test void servesPackagedProductAssetsWithoutExposingThePrivateLegalDirectory() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(Web.class, SeedFilesWebConfig.class);
            context.refresh();
            var mvc = webAppContextSetup(context).build();
            mvc.perform(get("/files/seed/tryon/top.png")).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
            mvc.perform(get("/files/seed/legal/demo-legal-document.pdf")).andExpect(status().isNotFound());
            mvc.perform(get("/files/seed/tryon/../legal/demo-legal-document.pdf")).andExpect(status().isNotFound());
        }
    }
}
