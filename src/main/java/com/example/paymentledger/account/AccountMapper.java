package com.example.paymentledger.account;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AccountMapper {
    @Select("INSERT INTO accounts (id, owner_id, currency, account_type) VALUES (#{id}, #{ownerId}, #{currency}, 'CUSTOMER') "
            + "RETURNING id, owner_id, btrim(currency) AS currency, account_type, balance_minor, created_at")
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    Account create(@Param("id") UUID id, @Param("ownerId") String ownerId, @Param("currency") String currency);

    @Select("SELECT id, owner_id, btrim(currency) AS currency, account_type, balance_minor, created_at "
            + "FROM accounts WHERE id = #{id} AND account_type = 'CUSTOMER' AND owner_id = #{ownerId}")
    Account findCustomer(@Param("id") UUID id, @Param("ownerId") String ownerId);

    @Select("SELECT id, owner_id, btrim(currency) AS currency, account_type, balance_minor, created_at "
            + "FROM accounts WHERE id IN (#{first}, #{second}) AND account_type = 'CUSTOMER' "
            + "AND owner_id = #{ownerId} ORDER BY id FOR UPDATE")
    List<Account> lockCustomersInIdOrder(@Param("first") UUID first, @Param("second") UUID second,
                                          @Param("ownerId") String ownerId);

    @Select("SELECT id, owner_id, btrim(currency) AS currency, account_type, balance_minor, created_at "
            + "FROM accounts WHERE id IN (#{first}, #{second}) ORDER BY id FOR UPDATE")
    List<Account> lockAccountsInIdOrder(@Param("first") UUID first, @Param("second") UUID second);

    @Select("SELECT id, owner_id, btrim(currency) AS currency, account_type, balance_minor, created_at "
            + "FROM accounts WHERE id IN (#{from}, #{to}, #{sourceSystem}, #{targetSystem}) ORDER BY id FOR UPDATE")
    List<Account> lockFxAccountsInIdOrder(@Param("from") UUID from, @Param("to") UUID to,
                                          @Param("sourceSystem") UUID sourceSystem,
                                          @Param("targetSystem") UUID targetSystem);

    @Update("UPDATE accounts SET balance_minor = balance_minor + #{delta} WHERE id = #{id}")
    int adjustBalance(@Param("id") UUID id, @Param("delta") long delta);
}
