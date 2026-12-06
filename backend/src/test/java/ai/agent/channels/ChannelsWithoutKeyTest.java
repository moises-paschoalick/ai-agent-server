package ai.agent.channels;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AGENT_SECRETS_KEY is optional: without it, only channels are unavailable. */
@SpringBootTest
@AutoConfigureMockMvc
class ChannelsWithoutKeyTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void creatingAChannelSaysWhichVariableIsMissing() throws Exception {
        mvc.perform(get("/channels")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/channels").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\",\"bot_token\":\"1:a\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("AGENT_SECRETS_KEY")));
    }
}
