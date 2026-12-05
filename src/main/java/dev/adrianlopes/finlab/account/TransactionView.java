package dev.adrianlopes.finlab.account;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * A transaction already formatted for the page (dates and money as text).
 */
public record TransactionView(String dateTime, String type, String amount, String balanceAfter) {

    private static final ZoneId BRAZIL_TIME = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    public static TransactionView from(Transaction transaction) {
        String description = switch (transaction.getType()) {
            case DEPOSIT -> "Deposit";
            case WITHDRAWAL -> "Withdrawal";
            case PIX_SENT -> "Pix to " + transaction.getCounterparty();
            case PIX_RECEIVED -> "Pix from " + transaction.getCounterparty();
        };
        boolean moneyIn = transaction.getType() == TransactionType.DEPOSIT
                || transaction.getType() == TransactionType.PIX_RECEIVED;
        return new TransactionView(
                transaction.getCreatedAt().atZoneSameInstant(BRAZIL_TIME).format(DATE_TIME),
                description,
                (moneyIn ? "+ " : "- ") + Money.format(transaction.getAmount()),
                Money.format(transaction.getBalanceAfter())
        );
    }
}
