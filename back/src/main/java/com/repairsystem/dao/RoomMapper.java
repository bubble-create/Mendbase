package com.repairsystem.dao;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.repairsystem.entity.Room;
import org.apache.ibatis.annotations.Param;

public interface RoomMapper {

    class RoomInfo extends Room {
        public String buildingName;
    }

    Page<RoomInfo> list(Page<RoomInfo> page, @Param("buildingId") Long buildingId, @Param("name") String name);

    RoomInfo detail(long id);

    Room lock(long id);

    int highestActiveComputer(long id);

    int disableComputer(long id);

    int restoreComputer(long id);

    int insert(Room room);

    int updateById(Room room);

    int deleteById(long id);
}
