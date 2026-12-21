package com.repairsystem.dao;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.repairsystem.entity.Administrator;
import org.apache.ibatis.annotations.Param;

public interface AdministratorMapper {

    Administrator byPhone(String phone);

    Administrator byId(long id);

    Page<Administrator> list(Page<Administrator> page, @Param("name") String name);

    int roleId(String name);

    long count();

    long countByPhoneAndRoleId(@Param("phone") String phone, @Param("roleId") int roleId);

    int insert(Administrator a);

    int update(Administrator a);

    int deleteById(long id);
}
