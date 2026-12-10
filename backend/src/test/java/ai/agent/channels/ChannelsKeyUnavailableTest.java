package ai.agent.channels;

import ai.agent.support.FakeTelegram;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Without AGENT_SECRETS_KEY and with a data directory that cannot take secrets.key, channels answer 400. */
@SpringBootTest
@AutoConfigureMockMvc
class ChannelsKeyUnavailableTest {

    private static final FakeTelegram telegram = new FakeTelegram();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.telegram.api-url", telegram::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;

    @AfterAll
    static void close() {
        telegram.close();
    }

    @Test
    void creatingAChannelSaysWhichVariableIsMissingWithoutCallingTelegram() throws Exception {
        assumeThat(dataDir.getFileSystem().supportedFileAttributeViews()).contains("posix");
        String assistant = JsonPath.read(mvc.perform(post("/v1/assistants").contentType(MediaType.APPLICATION_JSON)
                .content("{\"model\":\"stub:stub-model\"}")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
        Files.setPosixFilePermissions(dataDir, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeThat(Files.isWritable(dataDir)).as("running as root ignores permissions").isFalse();

            mvc.perform(post("/channels").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"x\",\"bot_token\":\"" + FakeTelegram.TOKEN + "\",\"assistant_id\":\"" + assistant + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.message").value(containsString("AGENT_SECRETS_KEY")));
        } finally {
            Files.setPosixFilePermissions(dataDir, PosixFilePermissions.fromString("rwx------"));
        }

        assertThat(telegram.calls).isEmpty();
        mvc.perform(get("/channels")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }
}
