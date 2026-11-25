package com.example.caseintake.llm;

import java.util.List;

/**
 * One request to the model.
 *
 * @param exchangeId  names the exchange, for example a document id. Fixtures are stored and found by this id,
 *                    not by the prompt text, so a recording stays usable when the catalog (and so the prompt) changes.
 * @param system      instructions for the model
 * @param user        the document and the task
 * @param attachments files the model should look at as well, for example a PDF page it must read as an image
 * @param json        whether the answer is JSON (the default) or plain text
 */
public record LlmRequest(String exchangeId, String system, String user, List<Attachment> attachments, boolean json) {

    /** A file sent to the model. Its bytes are sent but never recorded in a fixture; only a description is. */
    public record Attachment(String name, String mimeType, byte[] data) {

        /** What a fixture keeps instead of the bytes: enough to tell which file was sent. */
        public String describe() {
            return name + " (" + mimeType + ", " + data.length + " bytes, sha256 " + Digests.sha256(data) + ")";
        }
    }

    public LlmRequest {
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    /** A plain request for a JSON answer with no attachments. */
    public LlmRequest(String exchangeId, String system, String user) {
        this(exchangeId, system, user, List.of(), true);
    }
}
