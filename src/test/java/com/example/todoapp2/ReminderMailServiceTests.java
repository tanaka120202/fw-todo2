package com.example.todoapp2;

import java.time.LocalDate;
import java.util.List;
import java.util.Properties;

import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReminderMailServiceTests {
    private final LocalDate date = LocalDate.of(2026, 5, 3);
    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final ReminderMapper reminders = mock(ReminderMapper.class);

    @Test
    void buildsPlainTextAndHtmlPartsUsingTheTemplate() throws Exception {
        var message = new MimeMessage(Session.getInstance(new Properties()));
        when(sender.createMimeMessage()).thenReturn(message);
        when(reminders.findDueRecipients(date)).thenReturn(List.of(new ReminderRecipient("recipient@example.test", 2)));

        service(false).sendDaily(date);

        verify(sender).send(message);
        message.saveChanges();
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("recipient@example.test");
        var mixed = (Multipart) message.getContent();
        var alternative = (Multipart) mixed.getBodyPart(0).getContent();
        assertThat(alternative.getBodyPart(0).isMimeType("text/plain")).isTrue();
        assertThat(alternative.getBodyPart(0).getContent().toString()).contains("2 件");
        assertThat(alternative.getBodyPart(1).isMimeType("text/html")).isTrue();
        assertThat(alternative.getBodyPart(1).getContent().toString()).contains("<h1>ToDoの期限リマインダー</h1>");
    }

    @Test
    void sendsSimpleMailWhenPlainTextIsConfigured() {
        when(reminders.findDueRecipients(date)).thenReturn(List.of(new ReminderRecipient("recipient@example.test", 1)));

        service(true).sendDaily(date);

        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly("recipient@example.test");
        assertThat(message.getValue().getText()).contains("1 件");
    }

    private ReminderMailService service(boolean plainText) {
        var resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode("HTML");
        resolver.setCharacterEncoding("UTF-8");
        var engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return new ReminderMailService(sender, engine, reminders, "sender@example.test", plainText);
    }
}
