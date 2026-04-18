package com.digitalending.extraction.config;

import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;

@Configuration
public class WebClientConfig {

    @Bean("documentServiceWebClient")
    public WebClient documentServiceWebClient(
            @Value("${services.document-service.base-url}") String baseUrl,
            @Value("${services.document-service.timeout-seconds}") int timeoutSeconds) {
        return buildWebClient(baseUrl, timeoutSeconds);
    }

    @Bean("applicationServiceWebClient")
    public WebClient applicationServiceWebClient(
            @Value("${services.application-service.base-url}") String baseUrl,
            @Value("${services.application-service.timeout-seconds}") int timeoutSeconds) {
        return buildWebClient(baseUrl, timeoutSeconds);
    }

    @Bean("llmWebClient")
    public WebClient llmWebClient(LlmProperties props) {
        return buildWebClient(props.baseUrl(), props.timeoutSeconds());
    }

    private WebClient buildWebClient(String baseUrl, int timeoutSeconds) {
        HttpClient httpClient = HttpClient.create()
            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, timeoutSeconds * 1000)
            .responseTimeout(Duration.ofSeconds(timeoutSeconds));

        return WebClient.builder()
            .baseUrl(baseUrl)
            .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .clientConnector(new ReactorClientHttpConnector(httpClient))
            .build();
    }
}
