package lab.ledger;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class LedgerTest {
    @Autowired Ledger ledger;
    @Autowired JdbcTemplate db;
    UUID user;

    @BeforeEach void open() {
        user=ledger.open(UUID.randomUUID().toString().replace("-",""),"disabled");
    }
    @AfterEach void cleanup() {
        db.update("delete from transfers where owner=?",user);
        db.update("delete from pockets where owner=?",user);
        db.update("delete from clients where id=?",user);
    }
    Ledger.Transfer send(long cents) {
        return new Ledger.Transfer(UUID.randomUUID(),"Daily","Travel",cents);
    }
    long balance(String name) {
        return db.queryForObject("select cents from pockets where owner=? and name=?",Long.class,user,name);
    }
    @Test void invalidOrdersLeaveNoTrace() {
        for(var order:List.of(send(0),send(-1),send(125001),
            new Ledger.Transfer(UUID.randomUUID(),"Daily","Daily",12),
            new Ledger.Transfer(UUID.randomUUID(),"Unknown","Daily",12))) {
            assertThrows(ResponseStatusException.class,()->ledger.post(user,order));
        }
        assertTrue(ledger.summary(user).get("history").isEmpty());
        assertEquals(125000,balance("Daily"));
    }
    @Test void idempotentReplayAndConflict() {
        var order=send(509);
        assertTrue(ledger.post(user,order));
        assertFalse(ledger.post(user,order));
        var conflict=new Ledger.Transfer(order.requestId(),"Daily","Travel",510);
        var error=assertThrows(ResponseStatusException.class,()->ledger.post(user,conflict));
        assertEquals(409,error.getStatusCode().value());
        assertEquals(509,balance("Travel"));
        assertEquals(124491,balance("Daily"));
        assertEquals(1,ledger.summary(user).get("history").size());
    }
    List<Integer> race(Ledger.Transfer first,Ledger.Transfer second) throws Exception {
        CyclicBarrier ready=new CyclicBarrier(2);
        try(var workers=Executors.newFixedThreadPool(2)) {
            var futures=List.of(first,second).stream().map(order->workers.submit(()->{
                ready.await(5,TimeUnit.SECONDS);
                try{return ledger.post(user,order)?201:200;}
                catch(ResponseStatusException e){return e.getStatusCode().value();}
            })).toList();
            List<Integer> outcomes=new ArrayList<>();
            for(var f:futures) outcomes.add(f.get(10,TimeUnit.SECONDS));
            return outcomes.stream().sorted().toList();
        }
    }
    @Test void simultaneousWithdrawals() throws Exception {
        assertEquals(List.of(201,422),race(send(90000),send(90000)));
        assertEquals(35000,balance("Daily"));
        assertEquals(90000,balance("Travel"));
        assertEquals(1,ledger.summary(user).get("history").size());
    }
    @Test void simultaneousRetries() throws Exception {
        var order=send(1234);
        assertEquals(List.of(200,201),race(order,order));
        assertEquals(1234,balance("Travel"));
    }
    @Test void opposingTransfersPreserveTotal() throws Exception {
        var back=new Ledger.Transfer(UUID.randomUUID(),"Reserve","Daily",1000);
        var out=new Ledger.Transfer(UUID.randomUUID(),"Daily","Reserve",2000);
        assertEquals(List.of(201,201),race(out,back));
        assertEquals(160000,balance("Daily")+balance("Reserve"));
        assertEquals(124000,balance("Daily"));
    }
}
