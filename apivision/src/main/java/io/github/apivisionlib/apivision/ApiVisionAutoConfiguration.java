package io.github.apivisionlib.apivision;

import java.net.URI;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.util.ClassUtils;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "apivision", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(ApiVisionProperties.class)
public class ApiVisionAutoConfiguration implements WebMvcConfigurer {

    private final ApiVisionProperties properties;

    public ApiVisionAutoConfiguration(ApiVisionProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(properties.getPath() + "/**")
                .addResourceLocations("classpath:/apivision-ui/");
    }

    @Bean
    RouterFunction<ServerResponse> apiVisionRoutes(ObjectProvider<ApiVisionSecured> secured, Environment environment,
            ListableBeanFactory beans) {
        String path = properties.getPath();
        return RouterFunctions.route()
                .GET(path, this::toIndex)
                .GET(path + "/", this::toIndex)
                .GET(path + "/config.json", request -> {
                    Map<String, Object> config = new HashMap<>(Map.of(
                            "specUrl", contextPath(request) + properties.getSpecUrl(),
                            "login", secured.getIfAvailable() != null,
                            "name", environment.getProperty("spring.application.name", "")));
                    // Relative to the server URL, which already carries the context path.
                    if (servesGraphQl(beans)) {
                        config.put("graphqlPath", environment.getProperty("spring.graphql.http.path",
                                environment.getProperty("spring.graphql.path", "/graphql")));
                    }
                    List<String> wsdls = wsdlPaths(beans, environment);
                    if (!wsdls.isEmpty()) {
                        config.put("wsdlPaths", wsdls);
                    }
                    return ServerResponse.ok().body(config);
                })
                .build();
    }

    /** Spring for GraphQL creates this bean only when the application has a schema. Checked by name: it is optional. */
    private static boolean servesGraphQl(ListableBeanFactory beans) {
        String source = "org.springframework.graphql.execution.GraphQlSource";
        ClassLoader loader = ApiVisionAutoConfiguration.class.getClassLoader();
        return ClassUtils.isPresent(source, loader)
                && beans.getBeanNamesForType(ClassUtils.resolveClassName(source, loader), false, false).length > 0;
    }

    /** Spring Web Services serves each WSDL bean as {@code <path>/<bean name>.wsdl}. Also checked by name. */
    private static List<String> wsdlPaths(ListableBeanFactory beans, Environment environment) {
        String definition = "org.springframework.ws.wsdl.WsdlDefinition";
        ClassLoader loader = ApiVisionAutoConfiguration.class.getClassLoader();
        if (!ClassUtils.isPresent(definition, loader)) {
            return List.of();
        }
        String base = environment.getProperty("spring.webservices.path", "/services");
        return Arrays.stream(beans.getBeanNamesForType(ClassUtils.resolveClassName(definition, loader), false, false))
                .map(name -> base + "/" + name + ".wsdl")
                .toList();
    }

    private ServerResponse toIndex(ServerRequest request) {
        return ServerResponse.temporaryRedirect(
                URI.create(contextPath(request) + properties.getPath() + "/index.html")).build();
    }

    private static String contextPath(ServerRequest request) {
        return request.requestPath().contextPath().value();
    }
}
