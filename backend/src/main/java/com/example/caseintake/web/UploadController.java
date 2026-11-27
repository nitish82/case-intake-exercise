package com.example.caseintake.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** Adding a document from the screen, and telling the screen whether that is possible right now. */
@RestController
@RequestMapping("/api")
public class UploadController {

    /** Whether the screen may offer "Add document", and with which model. */
    public record AddSettings(boolean addDocuments, String model) {
    }

    private final UploadService uploads;
    private final LlmClientFactory llmFactory;

    public UploadController(UploadService uploads, LlmClientFactory llmFactory) {
        this.uploads = uploads;
        this.llmFactory = llmFactory;
    }

    @GetMapping("/settings")
    public AddSettings settings() {
        return new AddSettings(llmFactory.available(), llmFactory.model());
    }

    /** Multipart form: a file (.txt or .pdf) or a text field, and an optional id. */
    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadService.Uploaded add(@RequestParam(value = "file", required = false) MultipartFile file,
                                      @RequestParam(value = "text", required = false) String text,
                                      @RequestParam(value = "id", required = false) String id) throws IOException {
        return uploads.add(id,
                file == null ? null : file.getOriginalFilename(),
                file == null ? null : file.getBytes(),
                text);
    }
}
