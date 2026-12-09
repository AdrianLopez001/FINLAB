package dev.adrianlopes.finlab.report;

import dev.adrianlopes.finlab.account.AccountRepository;
import dev.adrianlopes.finlab.account.Money;
import dev.adrianlopes.finlab.security.FinlabUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * GET /report: the signed-in customer's last 12 months, printed as a receipt.
 */
@Controller
public class ReportController {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final AccountRepository accounts;
    private final MonthlyReportRepository report;

    public ReportController(AccountRepository accounts, MonthlyReportRepository report) {
        this.accounts = accounts;
        this.report = report;
    }

    /** A month formatted for the page. */
    public record Row(String key, String month, String moneyIn, String moneyOut, String outChange,
                      int operations, String closingBalance) {
    }

    @GetMapping("/report")
    @Transactional(readOnly = true)
    public String report(@AuthenticationPrincipal FinlabUser user, Model model) {
        long accountId = accounts.findIdByCustomerId(user.getCustomerId()).orElseThrow();
        List<Row> rows = report.lastTwelveMonths(accountId).stream().map(m -> new Row(
                m.month().toString(),
                m.month().format(MONTH),
                Money.format(m.moneyIn()),
                Money.format(m.moneyOut()),
                m.outChangePercent() == null ? "-" : String.format("%+d%%", m.outChangePercent()),
                m.operations(),
                Money.format(m.closingBalance()))).toList();
        model.addAttribute("firstName", user.getFirstName());
        model.addAttribute("months", rows);
        return "report";
    }
}
