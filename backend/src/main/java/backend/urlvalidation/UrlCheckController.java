package backend.urlvalidation;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/url-check")
public class UrlCheckController {

    public record UrlCheckRequest(String url, boolean authorized) {
    }

    private final UrlValidator urlValidator;

    public UrlCheckController(UrlValidator urlValidator) {
        this.urlValidator = urlValidator;
    }

    @PostMapping
    public UrlValidationResult check(@RequestBody UrlCheckRequest request) {
        if (!request.authorized()) {
            return UrlValidationResult.rejected(
                    "You must confirm that you own this website or have permission to test it.");
        }
        return urlValidator.validate(request.url());
    }
}
