package com.mkstudio.reminder;

import com.mkstudio.reminder.dto.ChurnRiskStudentResponse;
import com.mkstudio.reminder.dto.ReminderDispatchResponse;
import com.mkstudio.reminder.dto.ReminderRunSummaryResponse;
import com.mkstudio.student.dto.PagedResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/reminders")
public class AdminReminderController {

    private final ReminderService reminderService;

    public AdminReminderController(ReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @GetMapping("/dispatches")
    public PagedResponse<ReminderDispatchResponse> listDispatches(
            @RequestParam(required = false) ReminderType type,
            @RequestParam(required = false) ReminderDispatchStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return reminderService.listDispatches(type, status, page, size);
    }

    @GetMapping("/churn-risk")
    public List<ChurnRiskStudentResponse> listChurnRisk(
            @RequestParam(required = false) Integer days
    ) {
        return reminderService.listChurnRiskStudents(days);
    }

    @PostMapping("/run")
    public ReminderRunSummaryResponse run(
            @RequestParam(defaultValue = "false") boolean dryRun
    ) {
        return reminderService.runReminders(dryRun);
    }
}
