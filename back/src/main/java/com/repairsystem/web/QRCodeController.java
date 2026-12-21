package com.repairsystem.web;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.repairsystem.dao.RoomMapper;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ContentDisposition;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@SecurityRequirement(name="bearer")
public class QRCodeController {
    private final RoomMapper rooms;
    private final String reportUrl;

    QRCodeController(RoomMapper rooms, @Value("${repair.report-url}") String reportUrl) {
        this.rooms = rooms;
        this.reportUrl = reportUrl;
    }

    @GetMapping(value="/api/rooms/{id}/qrcodes", produces="application/zip")
    @ApiResponse(responseCode="200", description="每台电脑一张 PNG 的 ZIP 压缩包",
            content=@Content(mediaType="application/zip", schema=@Schema(type="string", format="binary")))
    public void download(@PathVariable long id, @RequestParam int start, @RequestParam int end,
                         @RequestParam(required=false) String mobileReportUrl,
                         HttpServletResponse response) throws IOException, WriterException {
        var room = rooms.detail(id);
        if (room == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (start < 1 || end < start || end > room.computerTotal || (long) end - start >= 500)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "每次可下载机房内连续 1 至 500 台电脑的二维码");
       //取配置里的报修地址
        String address = reportUrl;
        if (address.isBlank()) {
            //取download方法的请求地址中的请求参数里的报修地址
            address = mobileReportUrl;
            if (address == null || address.isBlank()) {
                //取当前请求的scheme+host+port+contextPath+report/
                address = ServletUriComponentsBuilder.fromCurrentContextPath().path("/report/").toUriString();
            }
        }
        URI target = mobileAddress(address);
        String filename = "repair-" + fileNamePart(room.buildingName) + "-" + fileNamePart(room.getRoomName())
                + "-" + start + "-" + end + ".zip";
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition",
                ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString());
        var encoder = new QRCodeWriter();
        try (var zip = new ZipOutputStream(response.getOutputStream())) {
            for (long number = start; number <= end; number++) {
                String url = UriComponentsBuilder.fromUri(target)
                        .replaceQueryParam("buildingId", room.buildingId).replaceQueryParam("roomId", id)
                        .replaceQueryParam("computerNumber", number).build(true).toUriString();
                zip.putNextEntry(new ZipEntry("computer-" + number + ".png"));
                MatrixToImageWriter.writeToStream(encoder.encode(url, BarcodeFormat.QR_CODE, 320, 320), "PNG", zip);
                zip.closeEntry();
            }
        }
    }

    private static URI mobileAddress(String address) {
        URI uri;
        try {
            uri = URI.create(address == null ? "" : address.strip());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报修地址格式无效");
        }
        String host = uri.getHost();
        if (host == null || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报修地址必须是有效的 HTTP 或 HTTPS 网址");
        }
        return uri;
    }

    private static String fileNamePart(String name) {
        return name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
    }
}
