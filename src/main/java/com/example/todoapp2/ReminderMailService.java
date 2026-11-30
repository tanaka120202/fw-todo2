package com.example.todoapp2;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Locale;

import jakarta.mail.MessagingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

@Service
@ConditionalOnProperty(name = "todo.mail.enabled", havingValue = "true")
public class ReminderMailService {
    private static final Logger log = LoggerFactory.getLogger(ReminderMailService.class);
    private static final String SUBJECT = "ToDoの期限リマインダー";

    private final JavaMailSender sender;
    private final SpringTemplateEngine templates;
    private final ReminderMapper reminders;
    private final String from;
    private final boolean plainText;

    public ReminderMailService(JavaMailSender sender, SpringTemplateEngine templates, ReminderMapper reminders,
                               @Value("${todo.mail.from}") String from,
                               @Value("${todo.mail.plain-text:false}") boolean plainText) {
        if (from.isBlank()) {
            throw new IllegalArgumentException("Configure TODO_SMTP_USERNAME or TODO_MAIL_FROM before enabling reminders.");
        }
        this.sender = sender;
        this.templates = templates;
        this.reminders = reminders;
        this.from = from;
        this.plainText = plainText;
    }

    @Async("emailExecutor")
    public void sendDaily(LocalDate date) {
        for (ReminderRecipient recipient : reminders.findDueRecipients(date)) {
            try {
                send(recipient, date);
            } catch (MessagingException | MailException failure) {
                log.warn("Reminder delivery failed exception={}", failure.getClass().getSimpleName());
            }
        }
    }

    private void send(ReminderRecipient recipient, LocalDate date) throws MessagingException {
        String text = date + " 時点で、期限が今日までの未完了ToDoが " + recipient.dueCount() + " 件あります。";
        if (plainText) {
            var message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(recipient.email());
            message.setSubject(SUBJECT);
            message.setText(text);
            sender.send(message);
            return;
        }

        var context = new Context(Locale.JAPANESE);
        context.setVariable("summary", text);
        var message = sender.createMimeMessage();
        var helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED,
                StandardCharsets.UTF_8.name());
        helper.setFrom(from);
        helper.setTo(recipient.email());
        helper.setSubject(SUBJECT);
        helper.setText(text, templates.process("mail/due-reminder", context));
        sender.send(message);
    }
}
