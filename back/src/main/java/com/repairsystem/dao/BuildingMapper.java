package com.repairsystem.dao;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.repairsystem.entity.Building;
import org.apache.ibatis.annotations.Param;

public interface BuildingMapper {

    Page<Building> list(Page<Building> page, @Param("name") String name);

    Building selectById(long id);

    int insert(Building b);

    int updateById(Building b);

    int deleteById(long id);
}
