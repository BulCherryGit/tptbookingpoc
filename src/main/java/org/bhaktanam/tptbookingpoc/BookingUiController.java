package org.bhaktanam.tptbookingpoc;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@Controller
public class BookingUiController {
    @GetMapping("/c/{slug}")
    public String clinicPage(@PathVariable String slug) {
        return "forward:/index.html";
    }
}
