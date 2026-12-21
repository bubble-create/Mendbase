package com.repairsystem.web;

import com.repairsystem.dao.BuildingMapper;
import com.repairsystem.dao.RoomMapper;
import com.repairsystem.entity.Building;
import com.repairsystem.entity.Room;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/report/locations")
public class ReportLocationController {
    public record BuildingOption(long id, String name) {
        BuildingOption(Building row) { this(row.buildingId, row.buildingName); }
    }

    public record RoomOption(long id, long buildingId, String name, int total) {
        RoomOption(Room row) { this(row.roomId, row.buildingId, row.roomName, row.computerTotal); }
    }

    private final BuildingMapper buildings;
    private final RoomMapper rooms;

    ReportLocationController(BuildingMapper buildings, RoomMapper rooms) {
        this.buildings = buildings;
        this.rooms = rooms;
    }

    @GetMapping("/buildings")
    public PageResult<BuildingOption> buildings(@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="20") int size) {
        var rows = buildings.list(PageResult.request(page, size), null);
        return new PageResult<>(rows.getCurrent(), rows.getSize(), rows.getTotal(),
                rows.getRecords().stream().map(BuildingOption::new).toList());
    }

    @GetMapping("/rooms")
    public PageResult<RoomOption> rooms(@RequestParam long buildingId,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int size) {
        var rows = rooms.list(PageResult.request(page, size), buildingId, null);
        return new PageResult<>(rows.getCurrent(), rows.getSize(), rows.getTotal(),
                rows.getRecords().stream().map(RoomOption::new).toList());
    }
}
