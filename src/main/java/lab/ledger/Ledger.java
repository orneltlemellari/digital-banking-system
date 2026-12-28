package lab.ledger;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Ledger {
    public record Transfer(UUID requestId, String debit, String credit, long cents) {}
    private final JdbcTemplate db;

    public Ledger(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional
    public UUID open(String username, String hash) {
        UUID id = UUID.randomUUID();
        db.update("insert into clients values(?,?,?)", id, username, hash);
        db.update("insert into pockets values(?, 'Daily', 125000), (?, 'Reserve', 35000), (?, 'Travel', 0)", id, id, id);
        return id;
    }

    @Transactional
    public boolean post(UUID owner, Transfer t) {
        if (t == null || t.requestId == null || t.debit == null || t.credit == null
                || t.debit.equals(t.credit) || t.cents <= 0 || t.cents > 160000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        // Always lock in the same order, including when two requests move money in reverse.
        var pockets = db.queryForList("""
            select name from pockets where owner=? and name in (?,?)
            order by name for update
            """, String.class, owner, t.debit, t.credit);
        if (pockets.size()!=2) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);

        // The unique key serializes duplicate requests. If the debit fails, the
        // transaction rolls back the transfer row as well.
        int inserted = db.update("""
            insert into transfers(owner,request_id,debit,credit,cents)
            values(?,?,?,?,?) on conflict(owner,request_id) do nothing
            """, owner,t.requestId,t.debit,t.credit,t.cents);
        if (inserted==0) {
            Boolean same = db.queryForObject("""
                select debit=? and credit=? and cents=? from transfers
                where owner=? and request_id=?
                """,Boolean.class,t.debit,t.credit,t.cents,owner,t.requestId);
            if (!Boolean.TRUE.equals(same)) throw new ResponseStatusException(HttpStatus.CONFLICT);
            return false;
        }
        int changed = db.update("""
            update pockets set cents=cents-? where owner=? and name=? and cents>=?
            """,t.cents,owner,t.debit,t.cents);
        if (changed!=1) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        db.update("update pockets set cents=cents+? where owner=? and name=?", t.cents,owner,t.credit);
        return true;
    }

    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,List<Map<String,Object>>> summary(UUID id) {
        return Map.of(
            "pockets",db.queryForList("select name,cents from pockets where owner=? order by name",id),
            "history",db.queryForList("""
                select request_id, debit, credit, cents, created from transfers
                where owner=? order by created desc, request_id
                """,id));
    }
}
