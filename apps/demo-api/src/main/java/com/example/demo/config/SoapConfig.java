package com.example.demo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.ws.wsdl.wsdl11.DefaultWsdl11Definition;
import org.springframework.xml.xsd.SimpleXsdSchema;
import org.springframework.xml.xsd.XsdSchema;

@Configuration
public class SoapConfig {

    @Bean
    XsdSchema usersSchema() {
        return new SimpleXsdSchema(new ClassPathResource("soap/users.xsd"));
    }

    /** Served as /services/users.wsdl, after the bean name. */
    @Bean
    DefaultWsdl11Definition users(XsdSchema usersSchema) {
        DefaultWsdl11Definition wsdl = new DefaultWsdl11Definition();
        wsdl.setPortTypeName("UsersPort");
        wsdl.setLocationUri("/services");
        wsdl.setTargetNamespace("http://example.com/demo/users");
        wsdl.setSchema(usersSchema);
        return wsdl;
    }
}
