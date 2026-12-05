package dev.adrianlopes.finlab.pix;

import dev.adrianlopes.finlab.account.DuplicateOperationException;
import dev.adrianlopes.finlab.account.Money;
import dev.adrianlopes.finlab.account.OperationException;
import dev.adrianlopes.finlab.security.FinlabUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PixController {

    private final PixService service;

    public PixController(PixService service) {
        this.service = service;
    }

    @GetMapping("/pix")
    public String backToHome() {
        return "redirect:/";
    }

    @PostMapping("/pix")
    public String send(@AuthenticationPrincipal FinlabUser user,
                       @RequestParam(required = false) String requestId,
                       @RequestParam(required = false) String key,
                       @RequestParam(required = false) String amount,
                       RedirectAttributes redirect) {
        try {
            PixService.Receipt receipt = service.send(user.getCustomerId(), requestId, key, amount);
            redirect.addFlashAttribute("message",
                    "Pix of " + Money.format(receipt.amount()) + " sent to " + receipt.payeeName() + ".");
        } catch (DuplicateOperationException e) {
            // Same form sent twice: the first copy was applied and its message is on screen.
        } catch (OperationException e) {
            redirect.addFlashAttribute("message", e.getMessage());
        }
        return "redirect:/#atm";
    }
}
