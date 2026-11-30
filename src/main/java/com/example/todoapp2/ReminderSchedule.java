package com.example.todoapp2;

import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "todo.mail.enabled", havingValue = "true")
public class ReminderSchedule {
    private static final String ZONE = "Asia/Tokyo";
    private final ReminderMailService mail;

    public ReminderSchedule(ReminderMailService mail) {
        this.mail = mail;
    }

    @Scheduled(cron = "0 0 9 * * *", zone = ZONE)
    public void sendReminders() {
        mail.sendDaily(LocalDate.now(ZoneId.of(ZONE)));
    }
}
