package com.example.paymentledger.account;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AccountMapper {
    @Select("INSERT INTO accounts (id, currency, account_type) VALUES (#{id}, #{currency}, 'CUSTOMER') "
            + "RETURNING id, btrim(currency) AS currency, account_type, balance_minor, created_at")
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    Account create(@Param("id") UUID id, @Param("currency") String currency);

    @Select("SELECT id, btrim(currency) AS currency, account_type, balance_minor, created_at "
            + "FROM accounts WHERE id = #{id} AND account_type = 'CUSTOMER'")
    Account findCustomer(@Param("id") UUID id);

    @Select("SELECT id, btrim(currency) AS currency, account_type, balance_minor, created_at "
            + "FROM accounts WHERE id IN (#{first}, #{second}) AND account_type = 'CUSTOMER' "
            + "ORDER BY id FOR UPDATE")
    List<Account> lockCustomersInIdOrder(@Param("first") UUID first, @Param("second") UUID second);

    @Select("SELECT id, btrim(currency) AS currency, account_type, balance_minor, created_at "
            + "FROM accounts WHERE id IN (#{first}, #{second}) ORDER BY id FOR UPDATE")
    List<Account> lockAccountsInIdOrder(@Param("first") UUID first, @Param("second") UUID second);

    @Update("UPDATE accounts SET balance_minor = balance_minor + #{delta} WHERE id = #{id}")
    int adjustBalance(@Param("id") UUID id, @Param("delta") long delta);
}
