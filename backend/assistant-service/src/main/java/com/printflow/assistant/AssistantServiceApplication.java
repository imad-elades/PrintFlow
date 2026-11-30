package com.printflow.assistant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@org.springframework.data.web.config.EnableSpringDataWebSupport(pageSerializationMode = org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO)
@SpringBootApplication
@ConfigurationPropertiesScan
public class AssistantServiceApplication {
    public static void main(String[] args) { SpringApplication.run(AssistantServiceApplication.class, args); }
}
