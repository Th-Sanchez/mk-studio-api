package com.mkstudio.portal;

import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class StudentPortalPrincipalResolver {

    private static final String REQUIRED_AUTHORITY = "SCOPE_STUDENT";
    private static final String REQUIRED_SCOPE = "STUDENT";

    private final StudentRepository studentRepository;

    public StudentPortalPrincipalResolver(StudentRepository studentRepository) {
        this.studentRepository = studentRepository;
    }

    public UUID resolveStudentId(Authentication authentication) {
        if (authentication == null || !hasStudentAuthority(authentication)) {
            throw new AccessDeniedException("Acesso exclusivo para alunos autenticados.");
        }
        if (!(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new AccessDeniedException("Token de aluno inválido.");
        }

        String scope = jwt.getClaimAsString("scope");
        if (!REQUIRED_SCOPE.equals(scope)) {
            throw new AccessDeniedException("Escopo de acesso inválido para o Portal do Aluno.");
        }

        String studentIdClaim = trimToNull(jwt.getClaimAsString("studentId"));
        String subject = trimToNull(jwt.getSubject());

        if (studentIdClaim != null && subject != null && !studentIdClaim.equals(subject)) {
            throw new AccessDeniedException("Token de aluno inválido.");
        }

        String rawId = studentIdClaim != null ? studentIdClaim : subject;
        if (rawId == null) {
            throw new AccessDeniedException("Token de aluno inválido.");
        }

        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException ex) {
            throw new AccessDeniedException("Token de aluno inválido.");
        }
    }

    public Student resolveActiveStudent(Authentication authentication) {
        UUID studentId = resolveStudentId(authentication);
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new BadCredentialsException("Cadastro inativo. Entre em contato com o estúdio."));
        if (student.getStatus() == StudentStatus.INACTIVE) {
            throw new BadCredentialsException("Cadastro inativo. Entre em contato com o estúdio.");
        }
        return student;
    }

    private static boolean hasStudentAuthority(Authentication authentication) {
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (REQUIRED_AUTHORITY.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
