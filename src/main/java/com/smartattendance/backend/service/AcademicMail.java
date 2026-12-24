package com.smartattendance.backend.service;

import lombok.RequiredArgsConstructor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

@Service @RequiredArgsConstructor @lombok.extern.slf4j.Slf4j
public class AcademicMail {
    private final JavaMailSender sender;
    public record Letter(String address,String title,String body){
        public String toString(){return "Letter[redacted]";}
    }
    @Async @TransactionalEventListener
    public void deliver(Letter letter){
        try{
            var message=new SimpleMailMessage();
            message.setTo(letter.address());message.setSubject(letter.title());message.setText(letter.body());
            sender.send(message);
        }catch(RuntimeException ex){log.warn("Academic email could not be delivered");}
    }
}
