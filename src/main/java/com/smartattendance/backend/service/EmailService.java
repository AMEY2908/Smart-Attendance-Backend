package com.smartattendance.backend.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Async
    public void sendLowAttendanceWarning(String toEmail, String studentName,
                                          String courseName, double percentage,int target) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);
            helper.setSubject("⚠️ Low Attendance Alert – " + courseName);
            helper.setText(buildEmailBody(studentName, courseName, percentage,target), true);

            mailSender.send(message);

        } catch (MessagingException | org.springframework.mail.MailException e) {
            log.warn("Attendance email failed");
        }
    }

    private String buildEmailBody(String studentName, String courseName, double percentage,int target) {
        return """
                <!DOCTYPE html>
                <html>
                <body style="font-family: Arial, sans-serif; background: #f4f4f4; padding: 20px;">
                  <div style="max-width: 500px; margin: auto; background: white; border-radius: 8px;
                              padding: 30px; box-shadow: 0 2px 8px rgba(0,0,0,0.1);">
                    <h2 style="color: #d32f2f;">⚠️ Low Attendance Warning</h2>
                    <p>Dear <strong>%s</strong>,</p>
                    <p>Your attendance in <strong>%s</strong> has fallen below the required threshold.</p>
                    <div style="background: #fff3e0; border-left: 4px solid #ff9800;
                                padding: 12px 16px; border-radius: 4px; margin: 16px 0;">
                      <p style="margin: 0; font-size: 18px;">
                        Current Attendance: <strong style="color: #d32f2f;">%.1f%%</strong>
                      </p>
                      <p style="margin: 4px 0 0; color: #666;">Minimum Required: <strong>%d%%</strong></p>
                    </div>
                    <p>Please ensure regular attendance to avoid academic consequences.</p>
                    <p style="color: #999; font-size: 12px; margin-top: 24px;">
                      — Smart Attendance System
                    </p>
                  </div>
                </body>
                </html>
                """.formatted(org.springframework.web.util.HtmlUtils.htmlEscape(studentName), org.springframework.web.util.HtmlUtils.htmlEscape(courseName), percentage,target);
    }
}
