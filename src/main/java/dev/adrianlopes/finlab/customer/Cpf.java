package dev.adrianlopes.finlab.customer;

/**
 * Brazilian CPF: 11 digits, the last two are check digits calculated from the first nine.
 */
public final class Cpf {

    private Cpf() {
        // utility class: only static methods
    }

    /** Keeps only the digits, so "123.456.789-09" and "12345678909" are the same CPF. */
    public static String normalize(String text) {
        return text == null ? "" : text.replaceAll("\\D", "");
    }

    public static boolean isValid(String text) {
        String cpf = normalize(text);
        if (cpf.length() != 11 || cpf.chars().distinct().count() == 1) {
            return false; // wrong size, or all digits equal (like 111.111.111-11)
        }
        return checkDigit(cpf, 9) == cpf.charAt(9) - '0'
                && checkDigit(cpf, 10) == cpf.charAt(10) - '0';
    }

    /** Weighted sum of the first {@code length} digits, as defined by the Receita Federal. */
    private static int checkDigit(String cpf, int length) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            sum += (cpf.charAt(i) - '0') * (length + 1 - i);
        }
        int rest = (sum * 10) % 11;
        return rest == 10 ? 0 : rest;
    }
}
