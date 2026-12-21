package com.repairsystem.web;

import com.repairsystem.dao.BuildingMapper;
import com.repairsystem.dao.RoomMapper;
import com.repairsystem.entity.Building;
import com.repairsystem.entity.Room;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name="bearer")
public class LocationController {
    public record BuildingInput(@NotBlank @Size(max=50) String name) {}
    public record RoomInput(@Positive long buildingId, @NotBlank @Size(max=50) String name, @Positive int computerTotal) {}

    private final BuildingMapper buildings;
    private final RoomMapper rooms;

    LocationController(BuildingMapper buildings, RoomMapper rooms) {
        this.buildings = buildings;
        this.rooms = rooms;
    }

    @GetMapping("/buildings")
    public PageResult<Building> buildings(@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="20") int size, @RequestParam(required=false) String name) {
        return PageResult.of(buildings.list(PageResult.request(page, size), name));
    }

    @GetMapping("/buildings/{id}")
    public Building building(@PathVariable long id) {
        var row = buildings.selectById(id);
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return row;
    }

    @PostMapping("/buildings")
    @ResponseStatus(HttpStatus.CREATED)
    public Building createBuilding(@RequestBody @Valid BuildingInput input) {
        var row = new Building();
        row.buildingName = input.name();
        buildings.insert(row);
        return row;
    }

    @PutMapping("/buildings/{id}")
    public Building rename(@PathVariable long id, @RequestBody @Valid BuildingInput input) {
        var row = new Building();
        row.buildingId = id;
        row.buildingName = input.name();
        if (buildings.updateById(row) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return row;
    }

    @DeleteMapping("/buildings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeBuilding(@PathVariable long id) {
        if (buildings.deleteById(id) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @GetMapping("/rooms")
    public PageResult<RoomMapper.RoomInfo> rooms(@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="10") int size, @RequestParam(required=false) Long buildingId,
            @RequestParam(required=false) String name) {
        return PageResult.of(rooms.list(PageResult.request(page, size), buildingId, name));
    }

    @GetMapping("/rooms/{id}")
    public RoomMapper.RoomInfo room(@PathVariable long id) {
        var row = rooms.detail(id);
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return row;
    }

    @PostMapping("/rooms")
    @ResponseStatus(HttpStatus.CREATED)
    public Room createRoom(@RequestBody @Valid RoomInput input) {
        var room = new Room();
        apply(room, input);
        room.computerDisable = 0;
        room.computerEnable = room.computerTotal;
        rooms.insert(room);
        return room;
    }

    @PutMapping("/rooms/{id}")
    @Transactional
    public Room updateRoom(@PathVariable long id, @RequestBody @Valid RoomInput input) {
        var room = rooms.lock(id);
        if (room == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (room.computerDisable > input.computerTotal() || rooms.highestActiveComputer(id) > input.computerTotal())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "有待维修电脑的编号大于新容量");
        apply(room, input);
        room.computerEnable = room.computerTotal - room.computerDisable;
        rooms.updateById(room);
        return room;
    }

    private static void apply(Room room, RoomInput input) {
        room.roomName = input.name();
        room.buildingId = input.buildingId();
        room.computerTotal = input.computerTotal();
    }

    @DeleteMapping("/rooms/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeRoom(@PathVariable long id) {
        if (rooms.deleteById(id) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
