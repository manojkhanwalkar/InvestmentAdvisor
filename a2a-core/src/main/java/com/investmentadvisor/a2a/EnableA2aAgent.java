package com.investmentadvisor.a2a;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Import;

/**
 * Turns a Spring Boot application into an A2A agent: serves its Agent Card and JSON-RPC endpoint, with the service
 * token and request size limit applied. The application supplies an {@link AgentSpec} bean and a {@link StageHandler}
 * bean and sets {@code a2a.service-token}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Import(A2aServerSupport.class)
public @interface EnableA2aAgent {
}
