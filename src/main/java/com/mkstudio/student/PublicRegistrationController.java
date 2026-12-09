package com.mkstudio.student;

import com.mkstudio.security.ClientIpResolver;
import com.mkstudio.student.dto.PublicRegistrationRequest;
import com.mkstudio.student.dto.PublicRegistrationResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/registrations")
public class PublicRegistrationController {

    private final StudentService studentService;
    private final ClientIpResolver clientIpResolver;

    public PublicRegistrationController(StudentService studentService, ClientIpResolver clientIpResolver) {
        this.studentService = studentService;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PublicRegistrationResponse register(
            @Valid @RequestBody PublicRegistrationRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        String userAgent = httpRequest.getHeader("User-Agent");
        return studentService.register(request, clientIp, userAgent);
    }
}
