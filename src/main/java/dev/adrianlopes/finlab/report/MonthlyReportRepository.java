package dev.adrianlopes.finlab.report;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/**
 * The monthly report is one Oracle SQL query: the database groups, sums and compares
 * the months, and Java only receives the finished rows (at most 12, never the whole statement).
 */
@Repository
public class MonthlyReportRepository {

    /*
     * ops      : each statement row with the month it belongs to, in Brasília time
     *            (a Pix at 23:30 on the 31st belongs to that month, even though it is already
     *            the next day in UTC).
     * monthly  : one row per month. KEEP (DENSE_RANK LAST ORDER BY id) takes balance_after
     *            from the month's last operation: the closing balance.
     * final    : LAG looks at the month before to compare what went out. It runs before
     *            FETCH FIRST, so the oldest month shown is still compared with the one before it.
     */
    private static final String MONTHLY_REPORT = """
            WITH ops AS (
                SELECT TRUNC(CAST(created_at AT TIME ZONE 'America/Sao_Paulo' AS DATE), 'MM') AS month,
                       id, type, amount, balance_after
                  FROM transactions
                 WHERE account_id = :accountId
            ),
            monthly AS (
                SELECT month,
                       SUM(CASE WHEN type IN ('DEPOSIT', 'PIX_RECEIVED') THEN amount ELSE 0 END) AS money_in,
                       SUM(CASE WHEN type IN ('WITHDRAWAL', 'PIX_SENT') THEN amount ELSE 0 END)  AS money_out,
                       COUNT(*)                                                                AS operations,
                       MAX(balance_after) KEEP (DENSE_RANK LAST ORDER BY id)                   AS closing_balance
                  FROM ops
                 GROUP BY month
            )
            SELECT month, money_in, money_out, operations, closing_balance,
                   ROUND(100 * (money_out - LAG(money_out) OVER (ORDER BY month))
                             / NULLIF(LAG(money_out) OVER (ORDER BY month), 0)) AS out_change_pct
              FROM monthly
             ORDER BY month DESC
             FETCH FIRST 12 ROWS ONLY
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public MonthlyReportRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<MonthlySummary> lastTwelveMonths(long accountId) {
        return jdbc.query(MONTHLY_REPORT, Map.of("accountId", accountId), (rs, row) -> new MonthlySummary(
                YearMonth.from(rs.getTimestamp("month").toLocalDateTime()),
                rs.getBigDecimal("money_in"),
                rs.getBigDecimal("money_out"),
                rs.getInt("operations"),
                rs.getBigDecimal("closing_balance"),
                rs.getObject("out_change_pct") == null ? null : rs.getInt("out_change_pct")));
    }
}
