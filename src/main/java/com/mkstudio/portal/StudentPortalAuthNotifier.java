package com.mkstudio.portal;

import com.mkstudio.student.Student;

public interface StudentPortalAuthNotifier {

    void sendAccessCode(
            Student student,
            StudentAuthChannel channel,
            String otpCode,
            String magicLinkUrl,
            long expirationMinutes
    );
}
