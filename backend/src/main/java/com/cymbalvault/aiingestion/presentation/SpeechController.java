package com.cymbalvault.aiingestion.presentation;

import com.cymbalvault.aiingestion.application.SpeechService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/speech")
@Tag(name = "Speech", description = "Turning spoken notes into text")
class SpeechController {

  record TextResponse(String text) {}

  private final SpeechService speech;

  SpeechController(SpeechService speech) {
    this.speech = speech;
  }

  /** The body is the recording itself. It is passed on to the AI provider and not kept. */
  @PostMapping
  TextResponse write(
      @RequestHeader(HttpHeaders.CONTENT_TYPE) MediaType contentType, InputStream recording)
      throws IOException {
    // One byte more than allowed is enough to know that it is too long.
    byte[] content = recording.readNBytes(SpeechService.MAX_BYTES + 1);
    return new TextResponse(
        speech.transcribe(contentType.getType() + "/" + contentType.getSubtype(), content));
  }
}
