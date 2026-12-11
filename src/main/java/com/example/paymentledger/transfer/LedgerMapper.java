package com.example.paymentledger.transfer;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface LedgerMapper {
    @Insert("INSERT INTO ledger_entries (transaction_id, account_id, currency, amount_minor) "
            + "VALUES (#{transactionId}, #{accountId}, #{currency}, #{amount})")
    int add(@Param("transactionId") UUID transactionId, @Param("accountId") UUID accountId,
            @Param("currency") String currency, @Param("amount") long amount);

    @Select("SELECT id, transaction_id, account_id, btrim(currency) AS currency, amount_minor, created_at "
            + "FROM ledger_entries WHERE account_id = #{accountId} ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}")
    List<LedgerEntry> list(@Param("accountId") UUID accountId, @Param("limit") int limit,
                           @Param("offset") int offset);

    @Select("SELECT COALESCE(SUM(amount_minor), 0) FROM ledger_entries WHERE account_id = #{accountId}")
    long balanceFromLedger(@Param("accountId") UUID accountId);

    record LedgerEntry(long id, UUID transactionId, UUID accountId, String currency,
                       long amountMinor, OffsetDateTime createdAt) {}
}
