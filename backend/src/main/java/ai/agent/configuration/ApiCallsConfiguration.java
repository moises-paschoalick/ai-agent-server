package ai.agent.configuration;

import ai.agent.audit.ApiCallInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** The programs' calls to the conversation routes, for the API item of Channels. */
@Configuration
public class ApiCallsConfiguration implements WebMvcConfigurer {

    private final ApiCallInterceptor interceptor;

    public ApiCallsConfiguration(ApiCallInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/v1/threads", "/v1/threads/**", "/threads", "/threads/**",
                "/chat", "/tools/result");
    }
}
