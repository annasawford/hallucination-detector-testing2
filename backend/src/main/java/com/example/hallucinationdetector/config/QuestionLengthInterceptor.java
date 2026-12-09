package com.example.hallucinationdetector.config;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import com.example.hallucinationdetector.service.AuditLogger;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
/**
 * Optional pre-controller question-length check. This component must be registered with
 * Spring MVC to run; the current /submit controller already enforces its own length limit.
 */
@Component
public class QuestionLengthInterceptor implements HandlerInterceptor {
    public static final int MAX_LENGTH = 1000;                //longest question allowed
    private final AuditLogger audit;                
    public QuestionLengthInterceptor(AuditLogger audit) {    //constructor, spring passes in auditLogger
        this.audit = audit;                                  //saves logger in field above so other method can use it
    }
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String question = request.getParameter("question");
        if (question != null && question.length() > MAX_LENGTH) {
            //writes securite line to log with length and page called
            audit.log("SECURITY question rejected (too long: " + question.length() + " characters) "
                    + request.getRequestURI());
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Your question is too long. Please keep it under " + MAX_LENGTH + " characters.");
            return false;
        }
        return true;
    }
}
