package com.campusresolve.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Configuration
public class StaticFrontendConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path uploadsDir = (Files.isDirectory(Paths.get("backend"))
                ? Paths.get("backend/uploads")
                : Paths.get("uploads")).toAbsolutePath().normalize();
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(uploadsDir.toUri().toString());

        Path frontendDir = (Files.isDirectory(Paths.get("Frontend"))
                ? Paths.get("Frontend")
                : Paths.get("../Frontend")).toAbsolutePath().normalize();
        registry.addResourceHandler("/**")
                .addResourceLocations(frontendDir.toUri().toString());
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/Students").setViewName("forward:/Students/Students-Dashboard.html");
        registry.addViewController("/Students/").setViewName("forward:/Students/Students-Dashboard.html");
        registry.addViewController("/Teachers").setViewName("forward:/Teachers/Teachers-Dashboard.html");
        registry.addViewController("/Teachers/").setViewName("forward:/Teachers/Teachers-Dashboard.html");
        registry.addViewController("/Complaint").setViewName("forward:/Complaint/Complaint-Dashboard.html");
        registry.addViewController("/Complaint/").setViewName("forward:/Complaint/Complaint-Dashboard.html");
        registry.addViewController("/Admin").setViewName("forward:/Admin/Admin-Dashboard.html");
        registry.addViewController("/Admin/").setViewName("forward:/Admin/Admin-Dashboard.html");
    }
}
