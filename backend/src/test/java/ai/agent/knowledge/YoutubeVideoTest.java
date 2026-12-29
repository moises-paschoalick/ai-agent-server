package ai.agent.knowledge;

import ai.agent.errors.ValidationException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class YoutubeVideoTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://www.youtube.com/watch?v=n1nBkfJDyZA", "https://www.youtube.com/watch?v=n1nBkfJDyZA&list=PL1&t=90s",
            "https://m.youtube.com/watch?app=desktop&v=n1nBkfJDyZA", "http://youtube.com/watch?v=n1nBkfJDyZA#t=1",
            "https://youtu.be/n1nBkfJDyZA?si=abc", "youtu.be/n1nBkfJDyZA", " www.youtube.com/watch?v=n1nBkfJDyZA ",
            "https://www.youtube.com/shorts/n1nBkfJDyZA", "https://www.youtube.com/live/n1nBkfJDyZA?feature=share",
            "https://www.youtube.com/embed/n1nBkfJDyZA", "https://music.youtube.com/watch?v=n1nBkfJDyZA", "HTTPS://YouTube.com/watch?v=n1nBkfJDyZA"})
    void onlyTheIdOfTheVideoIsUsed(String link) {
        YoutubeVideo video = YoutubeVideo.of(link, " ");
        assertThat(video).isEqualTo(new YoutubeVideo("n1nBkfJDyZA", null, null));
        assertThat(video.url()).isEqualTo("https://www.youtube.com/watch?v=n1nBkfJDyZA");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "n1nBkfJDyZA", "https://www.youtube.com/playlist?list=PL1", "https://www.youtube.com/@canal",
            "https://www.youtube.com/channel/UCsT0YIqwnpJCM-mx7-gSA4Q", "https://www.youtube.com/watch?list=PL1", "https://www.youtube.com/watch",
            "https://youtube.com.exemplo.com/watch?v=n1nBkfJDyZA", "https://youtube.com@exemplo.com/watch?v=n1nBkfJDyZA",
            "https://exemplo@youtube.com/watch?v=n1nBkfJDyZA", "https://exemplo.com/?u=https://youtu.be/n1nBkfJDyZA",
            "https://www.youtube.com/watch?v=curto", "https://www.youtube.com/watch?v=n1nBkfJDyZAx", "https://www.youtube.com/watch?v=n1nBkfJDy%2F",
            "https://youtu.be/", "https://youtu.be/n1nBkfJDyZA/x", "ftp://youtube.com/watch?v=n1nBkfJDyZA", "http://127.0.0.1/watch?v=n1nBkfJDyZA",
            "file:///watch?v=n1nBkfJDyZA", "https://", "isto não é um link", "https://www.youtube.com/shorts/"})
    void otherLinksAreRefused(String link) {
        assertThatThrownBy(() -> YoutubeVideo.of(link, null)).isInstanceOf(ValidationException.class).hasMessageContaining("one YouTube video");
    }

    @ParameterizedTest
    @ValueSource(strings = {"português", "p", "pt_BR", "pt-BR;x", "../x"})
    void languagesThatAreNotACodeAreRefused(String language) {
        assertThatThrownBy(() -> YoutubeVideo.of("https://youtu.be/n1nBkfJDyZA", language)).isInstanceOf(ValidationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pt", "pt-BR", "zh-Hans", "fil"})
    void languageCodesAreKept(String language) {
        assertThat(YoutubeVideo.of("https://youtu.be/n1nBkfJDyZA", language).language()).isEqualTo(language);
    }
}
