package com.repairsystem.web;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.repairsystem.dao.OrdersMapper;
import com.repairsystem.security.OrderAccess;
import com.repairsystem.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    public record TrackingRequest(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String trackingToken) {}
    public record Completion(@Size(max=2000) String remark) {}
    @JsonIgnoreProperties("remark")
    public record Edit(@NotBlank @Size(max=2000) String problem) {}
    private final OrdersMapper orders;
    private final OrderService service;

    OrderController(OrdersMapper orders, OrderService service) {
        this.orders = orders;
        this.service = service;
    }

    @PostMapping
    @Operation(summary="匿名提交报修")
    @ApiResponse(responseCode="409", description="这台电脑已有未完成的工单，或附件已关联其他工单")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<OrderService.Created> submit(@Valid @RequestBody OrderService.Report input) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(service.submit(input));
    }

    @PostMapping("/{id}/progress")
    @Operation(summary="凭查询码查看报修进度", description="使用提交报修时返回的 trackingToken。请妥善保存工单号和查询码。")
    @ApiResponse(responseCode="404", description="工单不存在或查询码不匹配")
    public ResponseEntity<OrderService.Progress> progress(@PathVariable long id, @Valid @RequestBody TrackingRequest input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.progress(id, input.trackingToken()));
    }

    @PostMapping(value="/{id}/progress/photo", produces={"image/png", "image/jpeg"})
    @Operation(summary="凭查询码查看该工单的报修照片")
    public ResponseEntity<byte[]> progressPhoto(@PathVariable long id, @Valid @RequestBody TrackingRequest input) {
        var photo = service.progressPhoto(id, input.trackingToken());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(photo.contentType())).body(photo.content());
    }

    @GetMapping
    @SecurityRequirement(name="bearer")
    @Operation(description="超级管理员可查看全部工单。普通管理员可查看待接单工单和自己接过的工单。")
    public PageResult<OrdersMapper.OrderInfo> list(@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="20") int size, @RequestParam(defaultValue="false") boolean history,
            @RequestParam(required=false) String keyword, Authentication user) {
        return PageResult.of(orders.list(PageResult.request(page, size), history, keyword, OrderAccess.visibilityOwner(user)));
    }

    @GetMapping("/{id}")
    @SecurityRequirement(name="bearer")
    public OrdersMapper.OrderInfo detail(@PathVariable long id, Authentication user) {
        Long owner = OrderAccess.visibilityOwner(user);
        var order = orders.detail(id, false, owner);
        if (order == null) order = orders.detail(id, true, owner);
        if (order == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return order;
    }

    @PostMapping("/{id}/accept")
    @Operation(description="所有管理员均可接取尚未分配的工单。")
    @SecurityRequirement(name="bearer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@PathVariable long id, Authentication user) {
        service.accept(id, OrderAccess.adminId(user));
    }

    @PostMapping("/{id}/complete")
    @SecurityRequirement(name="bearer")
    @ApiResponse(responseCode="404", description="工单不存在或当前账号不是接单人")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@PathVariable long id, @Valid @RequestBody Completion input, Authentication user) {
        service.complete(id, OrderAccess.adminId(user), input.remark());
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name="bearer")
    @ApiResponse(responseCode="404", description="工单不存在或当前账号无权编辑")
    @ApiResponse(responseCode="409", description="已完工工单不可编辑")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void edit(@PathVariable long id, @Valid @RequestBody Edit input, Authentication user) {
        service.edit(id, OrderAccess.adminId(user), OrderAccess.isSuperAdmin(user), input.problem());
    }

    @DeleteMapping("/{id}")
    @SecurityRequirement(name="bearer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, Authentication user) {
        service.delete(id, OrderAccess.adminId(user), OrderAccess.isSuperAdmin(user));
    }
}
