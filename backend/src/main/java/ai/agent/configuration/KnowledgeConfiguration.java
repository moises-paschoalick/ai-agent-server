package ai.agent.configuration;

import ai.agent.knowledge.KnowledgeAvailability;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Every route of the bases, files and vector stores answers 400 with the reason while the bases are unavailable. */
@Configuration
public class KnowledgeConfiguration implements WebMvcConfigurer {

    private final KnowledgeAvailability availability;

    public KnowledgeConfiguration(KnowledgeAvailability availability) {
        this.availability = availability;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                availability.require();
                return true;
            }
        }).addPathPatterns("/knowledge-bases", "/knowledge-bases/**", "/v1/files", "/v1/files/**", "/v1/vector_stores",
                "/v1/vector_stores/**").excludePathPatterns("/knowledge-bases/status");
    }
}
