package dev.adrianlopes.finlab.account;

import dev.adrianlopes.finlab.pix.PixService;
import dev.adrianlopes.finlab.security.FinlabUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * HTTP layer: receives requests, calls the service and chooses what to show.
 * No business rules here. The customer always comes from the session
 * (@AuthenticationPrincipal), never from a form field.
 */
@Controller
public class AccountController {

    private final AccountService service;
    private final PixService pixService;

    public AccountController(AccountService service, PixService pixService) {
        this.service = service;
        this.pixService = pixService;
    }

    @GetMapping("/")
    public String home(@AuthenticationPrincipal FinlabUser user, Model model) {
        if (user != null) {
            model.addAttribute("firstName", user.getFirstName());
            model.addAttribute("balance", Money.format(service.getBalance(user.getCustomerId())));
            model.addAttribute("requestId", UUID.randomUUID().toString());
            model.addAttribute("pixRequestId", UUID.randomUUID().toString());
            model.addAttribute("pixAvailable", Money.format(pixService.available(user.getCustomerId())));
            model.addAttribute("transactions", service.recentTransactions(user.getCustomerId())
                    .stream().map(TransactionView::from).toList());
        }
        return "home";
    }

    @GetMapping("/statement")
    public String statement(@AuthenticationPrincipal FinlabUser user, Model model) {
        model.addAttribute("firstName", user.getFirstName());
        model.addAttribute("balance", Money.format(service.getBalance(user.getCustomerId())));
        model.addAttribute("transactions", service.allTransactions(user.getCustomerId())
                .stream().map(TransactionView::from).toList());
        return "statement";
    }

    @GetMapping({"/deposit", "/withdraw"})
    public String backToHome() {
        return "redirect:/";
    }

    @PostMapping("/deposit")
    public String deposit(@AuthenticationPrincipal FinlabUser user,
                          @RequestParam(required = false) String requestId,
                          @RequestParam(required = false) String amount,
                          RedirectAttributes redirect) {
        try {
            BigDecimal deposited = service.deposit(user.getCustomerId(), requestId, amount);
            redirect.addFlashAttribute("message", "Deposited " + Money.format(deposited));
        } catch (DuplicateOperationException e) {
            // Same form sent twice: the first copy was applied and its message is on screen.
        } catch (OperationException e) {
            redirect.addFlashAttribute("message", e.getMessage());
        }
        return "redirect:/#atm"; // back to the ATM screen, already open
    }

    @PostMapping("/withdraw")
    public String withdraw(@AuthenticationPrincipal FinlabUser user,
                           @RequestParam(required = false) String requestId,
                           @RequestParam(required = false) String amount,
                           RedirectAttributes redirect) {
        try {
            BigDecimal withdrawn = service.withdraw(user.getCustomerId(), requestId, amount);
            redirect.addFlashAttribute("message", "Withdrew " + Money.format(withdrawn));
        } catch (DuplicateOperationException e) {
            // Same form sent twice: the first copy was applied and its message is on screen.
        } catch (OperationException e) {
            redirect.addFlashAttribute("message", e.getMessage());
        }
        return "redirect:/#atm"; // back to the ATM screen, already open
    }
}
