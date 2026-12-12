package com.example.paymentledger.fx;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface FxQuoteMapper {
    @Select("""
            INSERT INTO fx_quotes (id, owner_id, from_account_id, to_account_id, source_currency,
                                   target_currency, source_amount_minor, target_amount_minor, rate,
                                   provider, fetched_at, created_at, expires_at)
            VALUES (#{id}, #{ownerId}, #{from}, #{to}, #{sourceCurrency}, #{targetCurrency},
                    #{sourceAmount}, #{targetAmount}, #{rate}, #{provider}, #{fetchedAt}, now(), #{expiresAt})
            RETURNING id, owner_id, from_account_id, to_account_id, btrim(source_currency) AS source_currency,
                      btrim(target_currency) AS target_currency, source_amount_minor, target_amount_minor,
                      rate, provider, fetched_at, created_at, expires_at, used_at
            """)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    FxQuote create(@Param("id") UUID id, @Param("ownerId") String ownerId,
                   @Param("from") UUID from, @Param("to") UUID to,
                   @Param("sourceCurrency") String sourceCurrency, @Param("targetCurrency") String targetCurrency,
                   @Param("sourceAmount") long sourceAmount, @Param("targetAmount") long targetAmount,
                   @Param("rate") BigDecimal rate, @Param("provider") String provider,
                   @Param("fetchedAt") OffsetDateTime fetchedAt, @Param("expiresAt") OffsetDateTime expiresAt);

    @Select("SELECT id, owner_id, from_account_id, to_account_id, btrim(source_currency) AS source_currency, "
            + "btrim(target_currency) AS target_currency, source_amount_minor, target_amount_minor, rate, provider, "
            + "fetched_at, created_at, expires_at, used_at FROM fx_quotes "
            + "WHERE id = #{id} AND owner_id = #{ownerId} FOR UPDATE")
    FxQuote lock(@Param("id") UUID id, @Param("ownerId") String ownerId);

    @Update("UPDATE fx_quotes SET used_at = now() WHERE id = #{id} AND used_at IS NULL")
    int markUsed(@Param("id") UUID id);
}
