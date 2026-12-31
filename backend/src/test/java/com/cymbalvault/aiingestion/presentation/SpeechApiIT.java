package com.cymbalvault.aiingestion.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.aiingestion.application.SpeechService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class SpeechApiIT {

  @Autowired MockMvc mvc;
  @Autowired AiServiceStub ai;

  @BeforeEach
  void setUp() {
    ai.reset();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void writesDownWhatTheOwnerSays() throws Exception {
    say("audio/webm;codecs=opus", new byte[] {1, 2})
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.text").value("Todos son de los setenta"));
    ai.speech = " ";
    say("audio/mp4", new byte[] {1}).andExpect(jsonPath("$.code").value("nothing_heard"));
    ai.status = 503;
    say("audio/mp4", new byte[] {1})
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("speech_unreachable"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void sendsNothingThatIsNoShortRecording() throws Exception {
    say("text/html", new byte[] {1}).andExpect(jsonPath("$.code").value("recording_not_supported"));
    say("audio/webm", new byte[SpeechService.MAX_BYTES + 1])
        .andExpect(jsonPath("$.code").value("recording_too_long"));
    say("audio/webm", new byte[0]).andExpect(jsonPath("$.code").value("nothing_heard"));
    assertThat(ai.requests).isEmpty();
  }

  @Test
  void isOnlyForTheOwner() throws Exception {
    say("audio/webm", new byte[] {1}).andExpect(status().isUnauthorized());
    assertThat(ai.requests).isEmpty();
  }

  private ResultActions say(String contentType, byte[] recording) throws Exception {
    return mvc.perform(
        post("/api/speech")
            .with(csrfCookie())
            .header("Content-Type", contentType)
            .content(recording));
  }
}
