package com.mkstudio.reminder;

import com.mkstudio.student.Student;

public interface ReminderChannelSender {

    record DispatchResult(ReminderChannel channel, String recipient) {
    }

    DispatchResult sendToStudent(Student student, ReminderType type, String subject, String message);

    DispatchResult sendInternalChurnAlert(Student student, String message);
}
