package lab.ledger;

import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class Accounts {
    record Credentials(String username, String password) {}
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(11);
    private final Ledger ledger;
    private final JdbcTemplate db;

    Accounts(Ledger ledger, JdbcTemplate db) {
        this.ledger = ledger;
        this.db = db;
    }

    private UUID owner(HttpSession session) {
        UUID id = (UUID)session.getAttribute("owner");
        if (id==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return id;
    }

    @PostMapping(value="/{operation:register|login}",consumes="application/json",headers="X-Ledger=1")
    public void authenticate(@PathVariable String operation, @RequestBody Credentials input, HttpServletRequest request) {
        if (input.username==null || !input.username.matches("[a-zA-Z0-9_]{3,32}")
             || input.password==null || input.password.length()<10 || input.password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID id;
        if ("register".equals(operation)) {
            try {
                id=ledger.open(input.username,encoder.encode(input.password));
            } catch (DuplicateKeyException duplicate) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        } else {
            var rows=db.queryForList("select id,password_hash from clients where username=?",input.username);
            if (rows.isEmpty() || !encoder.matches(input.password,(String)rows.getFirst().get("password_hash")))
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            id=(UUID)rows.getFirst().get("id");
        }
        request.getSession().invalidate();
        request.getSession(true).setAttribute("owner",id);
    }

    @GetMapping("/statement")
    public Object summary(HttpSession session) {
        return ledger.summary(owner(session));
    }

    @PostMapping(value="/transfer",consumes="application/json",headers="X-Ledger=1")
    public Map<String,Boolean> transfer(@RequestBody Ledger.Transfer transfer,HttpSession session) {
        return Map.of("posted",ledger.post(owner(session),transfer));
    }

    @PostMapping(value="/logout",headers="X-Ledger=1")
    public void logout(HttpSession session) {
        session.invalidate();
    }
}
