package com.smartattendance.backend.controller;

import com.smartattendance.backend.dto.GenerateQrRequest;
import com.smartattendance.backend.dto.GenerateQrResponse;
import com.smartattendance.backend.dto.ScanQrRequest;
import com.smartattendance.backend.dto.ScanQrResponse;
import com.smartattendance.backend.service.QrService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/qr")
@RequiredArgsConstructor
public class QrController {

    private final QrService qrService;

    @PostMapping("/generate")
    public GenerateQrResponse generate(@Valid @RequestBody GenerateQrRequest request) {
        return qrService.generate(request);
    }

    @PostMapping("/scan")
    public ScanQrResponse scan(@Valid @RequestBody ScanQrRequest request) {
        return qrService.scan(request);
    }
}
