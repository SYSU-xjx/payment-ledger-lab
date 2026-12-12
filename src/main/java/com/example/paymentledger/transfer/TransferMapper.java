package com.example.paymentledger.transfer;

import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface TransferMapper {
    @Select("""
            INSERT INTO transfers (id, transaction_type, from_account_id, to_account_id, currency,
                                   amount_minor, target_currency, target_amount_minor, fx_quote_id,
                                   status, caller_id, idempotency_key, request_hash)
            VALUES (#{id}, #{type}, #{from}, #{to}, #{currency}, #{amount}, #{targetCurrency},
                    #{targetAmount}, #{quoteId}, 'PENDING', #{callerId}, #{key}, #{hash})
            ON CONFLICT (caller_id, idempotency_key) DO NOTHING
            RETURNING id, transaction_type AS type, from_account_id, to_account_id, btrim(currency) AS currency,
                      amount_minor, btrim(target_currency) AS target_currency, target_amount_minor,
                      fx_quote_id, status, failure_code, request_hash, created_at
            """)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    TransferRecord reserve(@Param("id") UUID id, @Param("type") String type,
                           @Param("from") UUID from, @Param("to") UUID to,
                           @Param("currency") String currency, @Param("amount") long amount,
                           @Param("targetCurrency") String targetCurrency,
                           @Param("targetAmount") long targetAmount, @Param("quoteId") UUID quoteId,
                           @Param("callerId") String callerId, @Param("key") String key,
                           @Param("hash") String hash);

    @Select("SELECT id, transaction_type AS type, from_account_id, to_account_id, btrim(currency) AS currency, "
            + "amount_minor, btrim(target_currency) AS target_currency, target_amount_minor, fx_quote_id, "
            + "status, failure_code, request_hash, created_at FROM transfers "
            + "WHERE caller_id = #{callerId} AND idempotency_key = #{key}")
    TransferRecord findByKey(@Param("callerId") String callerId, @Param("key") String key);

    @Select("SELECT id, transaction_type AS type, from_account_id, to_account_id, btrim(currency) AS currency, "
            + "amount_minor, btrim(target_currency) AS target_currency, target_amount_minor, fx_quote_id, "
            + "status, failure_code, request_hash, created_at FROM transfers WHERE id = #{id} AND caller_id = #{callerId}")
    TransferRecord findById(@Param("id") UUID id, @Param("callerId") String callerId);

    @Update("UPDATE transfers SET status = #{status}, failure_code = #{failureCode} WHERE id = #{id}")
    int finish(@Param("id") UUID id, @Param("status") String status,
               @Param("failureCode") String failureCode);

    record TransferRecord(UUID id, String type, UUID fromAccountId, UUID toAccountId,
                          String currency, long amountMinor, String targetCurrency,
                          long targetAmountMinor, UUID fxQuoteId, String status,
                          String failureCode, String requestHash, java.time.OffsetDateTime createdAt) {
        TransferResult result() {
            return new TransferResult(id, type, fromAccountId, toAccountId, currency,
                    amountMinor, targetCurrency, targetAmountMinor, fxQuoteId, status, failureCode, createdAt);
        }
    }
}
