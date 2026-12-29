package com.example.changes;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.ws.config.annotation.WsConfigurer;
import org.springframework.ws.server.EndpointInterceptor;
import org.springframework.ws.soap.server.endpoint.interceptor.PayloadValidatingInterceptor;
import org.springframework.ws.wsdl.wsdl11.DefaultWsdl11Definition;
import org.springframework.xml.xsd.SimpleXsdSchema;
import org.springframework.xml.xsd.XsdSchema;

import java.util.List;

/** WSDL at /services/changes.wsdl. Every request and response is checked against the schema. */
@Configuration(proxyBeanMethods = false)
class SoapConfig implements WsConfigurer {

    @Override
    public void addInterceptors(List<EndpointInterceptor> interceptors) {
        PayloadValidatingInterceptor validator = new PayloadValidatingInterceptor();
        validator.setXsdSchema(schema());
        validator.setValidateRequest(true);
        validator.setValidateResponse(true);
        try {
            validator.afterPropertiesSet();
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        interceptors.add(validator);
    }

    @Bean(name = "changes")
    DefaultWsdl11Definition changes(XsdSchema schema) {
        DefaultWsdl11Definition definition = new DefaultWsdl11Definition();
        definition.setPortTypeName("ChangesPort");
        definition.setLocationUri("/services");
        definition.setTargetNamespace(ChangeEndpoint.NAMESPACE);
        definition.setSchema(schema);
        return definition;
    }

    @Bean
    static XsdSchema schema() {
        return new SimpleXsdSchema(new ClassPathResource("changes.xsd"));
    }
}
