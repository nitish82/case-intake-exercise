package com.example.caseintake.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Adding a document from the screen, and telling the screen whether that is possible right now. Adding costs model
 * credits, so a hosted copy can require a password (app.upload-password, for example from the APP_UPLOAD_PASSWORD
 * environment variable). Locally no password is set and none is asked for.
 */
@RestController
@RequestMapping("/api")
public class UploadController {

    /** Whether the screen may offer "Add document", with which model, and whether it must ask for a password. */
    public record AddSettings(boolean addDocuments, String model, boolean passwordRequired) {
    }

    static final String PASSWORD_HEADER = "X-Upload-Password";

    private final UploadService uploads;
    private final LlmClientFactory llmFactory;
    private final byte[] password;

    public UploadController(UploadService uploads, LlmClientFactory llmFactory,
                            @Value("${app.upload-password:}") String password) {
        this.uploads = uploads;
        this.llmFactory = llmFactory;
        this.password = password.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/settings")
    public AddSettings settings() {
        return new AddSettings(llmFactory.available(), llmFactory.model(), password.length > 0);
    }

    /** Multipart form: a file (.txt or .pdf) or a text field, and an optional id. */
    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadService.Uploaded add(@RequestParam(value = "file", required = false) MultipartFile file,
                                      @RequestParam(value = "text", required = false) String text,
                                      @RequestParam(value = "id", required = false) String id,
                                      @RequestHeader(value = PASSWORD_HEADER, required = false) String given) throws IOException {
        if (password.length > 0) {
            byte[] attempt = (given == null ? "" : given).getBytes(StandardCharsets.UTF_8);
            // Compared in constant time, so the answer time does not reveal how much of a guess was right.
            if (!MessageDigest.isEqual(password, attempt)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "The password for adding documents is not right.");
            }
        }
        return uploads.add(id,
                file == null ? null : file.getOriginalFilename(),
                file == null ? null : file.getBytes(),
                text);
    }
}
