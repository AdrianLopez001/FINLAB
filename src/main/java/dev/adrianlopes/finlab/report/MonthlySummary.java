package dev.adrianlopes.finlab.report;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * One month of an account, as the report query returns it.
 *
 * @param outChangePercent how much more (or less) went out than in the month before;
 *                         null when the month before had nothing going out
 */
public record MonthlySummary(YearMonth month, BigDecimal moneyIn, BigDecimal moneyOut, int operations,
                             BigDecimal closingBalance, Integer outChangePercent) {
}
