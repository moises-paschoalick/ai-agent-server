package com.agentcore.services;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JokeDictionaryTest {

    private final JokeDictionary dictionary = new JokeDictionary();

    @Test
    void loadsAtLeastTwentyDistinctEntriesPerList() {
        assertThat(dictionary.adjectives()).hasSizeGreaterThanOrEqualTo(20).doesNotHaveDuplicates();
        assertThat(dictionary.contents()).hasSizeGreaterThanOrEqualTo(20).doesNotHaveDuplicates();
    }

    @Test
    void drawsOnlyFromTheLists() {
        for (int i = 0; i < 500; i++) {
            assertThat(dictionary.adjectives()).contains(dictionary.randomAdjective());
            assertThat(dictionary.contents()).contains(dictionary.randomContent());
        }
    }

    @Test
    void rejectsShortDictionary() {
        List<String> short19 = words(19);
        assertThatThrownBy(() -> new JokeDictionary(new JokeDictionary.Terms(short19, words(20))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("adjectives");
    }

    @Test
    void rejectsDuplicates() {
        List<String> duplicated = new ArrayList<>(words(20));
        duplicated.add("w0");
        assertThatThrownBy(() -> new JokeDictionary(new JokeDictionary.Terms(words(20), duplicated)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("duplicate contents");
    }

    private static List<String> words(int count) {
        return IntStream.range(0, count).mapToObj(i -> "w" + i).toList();
    }
}
