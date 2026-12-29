package com.example.events;

import graphql.analysis.MaxQueryComplexityInstrumentation;
import graphql.analysis.MaxQueryDepthInstrumentation;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import graphql.execution.instrumentation.Instrumentation;

/** Stops oversized queries. The limits still leave room for the introspection a docs UI sends. */
@Configuration(proxyBeanMethods = false)
class GraphQlLimits {

    @Bean
    Instrumentation maxDepth() {
        return new MaxQueryDepthInstrumentation(20);
    }

    @Bean
    Instrumentation maxComplexity() {
        return new MaxQueryComplexityInstrumentation(300);
    }
}
