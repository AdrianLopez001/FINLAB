package dev.adrianlopes.finlab.customer;

import dev.adrianlopes.finlab.account.OperationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class SignUpController {

    private final CustomerService service;

    public SignUpController(CustomerService service) {
        this.service = service;
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/signup")
    public String signUpForm() {
        return "signup";
    }

    @PostMapping("/signup")
    public String signUp(@RequestParam(required = false) String name,
                         @RequestParam(required = false) String cpf,
                         @RequestParam(required = false) String email,
                         @RequestParam(required = false) String password,
                         Model model,
                         RedirectAttributes redirect) {
        try {
            service.signUp(name, cpf, email, password);
            redirect.addFlashAttribute("message", "Account created. Sign in to use the ATM.");
            return "redirect:/login";
        } catch (OperationException e) {
            model.addAttribute("message", e.getMessage());
            model.addAttribute("name", name);
            model.addAttribute("cpf", cpf);
            model.addAttribute("email", email);
            return "signup";
        }
    }
}
