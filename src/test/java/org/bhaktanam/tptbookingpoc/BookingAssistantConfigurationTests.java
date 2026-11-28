package org.bhaktanam.tptbookingpoc;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "mailtrap.api-token=",
        "app.ai.enabled=true",
        "spring.datasource.url=jdbc:h2:mem:assistantbooking;DB_CLOSE_DELAY=-1",
        "spring.ai.openai.api-key="
})
@AutoConfigureMockMvc
class BookingAssistantConfigurationTests {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmailNotificationSender emailSender;

    @Test
    void assistantStartsWithoutCredentialsAndReportsMissingApiKeyClearly() throws Exception {
        mockMvc.perform(post("/c/sunrise-dental/api/public/assistant/chat")
                        .header("Host", "localhost")
                        .contentType("application/json")
                        .content("{\"conversationId\":\"00000000-0000-0000-0000-000000000001\",\"message\":\"Hello\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Set OPENAI_API_KEY before enabling the AI assistant."));
    }
}
