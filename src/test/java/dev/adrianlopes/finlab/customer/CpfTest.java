package dev.adrianlopes.finlab.customer;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CpfTest {

    @ParameterizedTest
    @ValueSource(strings = {"529.982.247-25", "52998224725", "111.444.777-35"})
    void acceptsValidCpfWithOrWithoutPunctuation(String cpf) {
        assertThat(Cpf.isValid(cpf)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"529.982.247-26", "111.111.111-11", "00000000000", "1234567890", "123456789012", "abc", ""})
    void rejectsInvalidCpf(String cpf) {
        assertThat(Cpf.isValid(cpf)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"529.982.247-25", " 529 982 247 25 "})
    void normalizeKeepsOnlyDigits(String cpf) {
        assertThat(Cpf.normalize(cpf)).isEqualTo("52998224725");
    }
}
