package com.repairsystem.web;

import com.repairsystem.dao.AttachmentMapper;
import com.repairsystem.security.OrderAccess;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.io.*;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@EnableScheduling
@RequestMapping("/api/attachments")
public class AttachmentController {
    public record Uploaded(UUID id) {}
    private final AttachmentMapper attachments;

    AttachmentController(AttachmentMapper attachments) { this.attachments = attachments; }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Uploaded upload(@RequestPart("file") MultipartFile file) throws IOException {
        byte[] bytes = file.getBytes();
        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw invalidImage();
            var reader = readers.next();
            try {
                reader.setInput(stream);
                String type = switch (reader.getFormatName().toLowerCase(java.util.Locale.ROOT)) {
                    case "png" -> "image/png";
                    case "jpeg", "jpg" -> "image/jpeg";
                    default -> throw invalidImage();
                };
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 25_000_000) throw invalidImage();
                reader.read(0);
                UUID id = UUID.randomUUID();
                attachments.insert(id.toString(), type, bytes);
                return new Uploaded(id);
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw invalidImage();
        }
    }

    private static ResponseStatusException invalidImage() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "仅支持最多 2500 万像素的 PNG 或 JPEG 图片");
    }

    @SecurityRequirement(name="bearer")
    @GetMapping(value="/{id}", produces={"image/png", "image/jpeg"})
    public ResponseEntity<byte[]> download(@PathVariable UUID id, Authentication user) {
        var image = attachments.get(id.toString(), OrderAccess.visibilityOwner(user));
        if (image == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.contentType())).body(image.content());
    }

    @Scheduled(cron="0 0 3 * * *")
    public void purgeUnused() { attachments.purgeUnused(); }
}
