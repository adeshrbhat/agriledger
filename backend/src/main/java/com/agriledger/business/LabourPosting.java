package com.agriledger.business;

import static com.agriledger.common.Database.*;
import com.agriledger.common.Database;
import com.agriledger.security.Actor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class LabourPosting {
    private final Finance finance;
    private final Database db;

    public LabourPosting(Finance finance,Database db){this.finance=finance;this.db=db;}

    public void mirror(Actor actor,long entry,long employee,LocalDate date,String kind,BigDecimal amount,Long payment) {
        if (amount.signum()==0) return;
        long account;
        String method=null;
        if (payment!=null) {
            var row=db.one("SELECT business_account_id,method FROM payments WHERE farm_id=? AND id=?",actor.farm(),payment);
            account=row.get("business_account_id")==null ? finance.system(actor,"LABOUR_CLEARING")
                    : finance.cash(actor,(Long)row.get("business_account_id"));
            method=(String)row.get("method");
        } else account=finance.system(actor,kind.equals("OPENING")?"CAPITAL":"LABOUR");
        var scope=Finance.Scope.of(db.one("""
                SELECT s.plantation_id,s.block_id FROM ledger_entries l
                LEFT JOIN work_sessions s ON s.farm_id=l.farm_id AND s.id=l.session_id WHERE l.farm_id=? AND l.id=?
                """,actor.farm(),entry));
        var posting=new Finance.Posting(date,"WORKER_"+kind,"Worker ledger #"+entry,scope,null,null,null,null,"",method);
        finance.post(actor,posting,List.of(new Finance.Line(account,amount),
                new Finance.Line(finance.system(actor,"WAGES_PAYABLE"),amount.negate())),null,null,"worker-ledger:"+entry,employee);
    }
}
