package studio.jiangnan.knowledge.controller;


import com.jayway.jsonpath.internal.path.ArraySliceOperation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.common.core.R;
import studio.jiangnan.knowledge.domain.KnowledgeBase;
import studio.jiangnan.knowledge.dto.KnowledgeCreateDTO;
import studio.jiangnan.knowledge.dto.KnowledgeUpdateDTO;
import studio.jiangnan.knowledge.service.IKnowledgeService;

import javax.validation.Valid;

// 添加Tag注解，用于API文档分组
@Tag(name = "知识库管理 (Admin)", description = "提供知识库的上传与维护接口")
@RestController
@RequestMapping("/api/admin/knowledge")
@RequiredArgsConstructor
public class AdminKnowledgeController {

    private final IKnowledgeService knowledgeService;

    /**
     * 上传知识库JSON文件
     * @param file 用户上传的文件 (multipart/form-data)
     * @return 返回处理结果
     */
    // 使用正确的 @Operation 注解
    @Operation(summary = "上传知识库JSON文件",
            description = "管理员接口。上传文件后，系统将进行去重处理并存入数据库，然后自动热加载到内存。这是一个耗时操作，建议异步处理。",
            security = @SecurityRequirement(name = "bearerAuth"))
    @PreAuthorize("hasAuthority('ROLE_ADMIN')") // 确保只有'ROLE_ADMIN'角色的用户可以访问
    @PostMapping("/upload")
    public ResponseEntity<R<String>> uploadKnowledgeFile(@RequestParam("file") MultipartFile file) {

        // 1. 文件校验
        if (file.isEmpty() || !isJsonFile(file)) {
            return ResponseEntity.badRequest().body(R.fail("文件为空或非JSON格式，请检查后重试。"));
        }

        try {
            // 2. 调用核心服务处理文件
            String resultMessage = knowledgeService.processKnowledgeFile(file);

            // 3. 成功响应
            return ResponseEntity.ok(R.success(resultMessage));

        } catch (Exception e) {
            // 4. 异常处理
            // 在Service层我们已经记录了详细错误日志，这里给前端返回一个通用的失败信息
            return ResponseEntity.internalServerError().body(R.fail("处理文件时发生内部错误：" + e.getMessage()));
        }
    }

    /**
     *分页查询知识库条目接口
     */
    @Operation(summary = "分页查询知识库条目")
    @GetMapping //默认路径
    public ResponseEntity<R<PageVO<KnowledgeBase>>> listKnowledge(
            @RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize,
            @RequestParam(value = "keyword", required = false) String keyword) {

        PageVO<KnowledgeBase> pageData = knowledgeService.listKnowledgeByPage(pageNum, pageSize, keyword);
        return ResponseEntity.ok(R.success(pageData));
    }

    /**
     * 辅助方法：简单校验文件是否为JSON格式
     */
    private boolean isJsonFile(MultipartFile file) {
        String fileName = file.getOriginalFilename();
        if (fileName == null) {
            return false;
        }
        String contentType = file.getContentType();
        return fileName.toLowerCase().endsWith(".json") || "application/json".equals(contentType);
    }

    @Operation(summary = "新增知识条目")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @PostMapping
    public ResponseEntity<R<KnowledgeBase>> createKnowledge(
            @Valid @RequestBody KnowledgeCreateDTO createDTO) {

        KnowledgeBase createdKnowledge = knowledgeService.createKnowledge(createDTO);

        // 对于创建成功的操作，返回 HTTP 201 Created 是最佳实践
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(R.success("创建成功", createdKnowledge));
    }

    /**
     * 修改知识条目接口
     */
    @Operation(summary = "修改知识条目", description = "根据ID完整更新一条知识记录。")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @PutMapping("/{id}") // 使用路径参数 {id} 来指定要更新的资源
    public ResponseEntity<R<KnowledgeBase>> updateKnowledge(
            @PathVariable Long id, // 使用 @PathVariable 获取路径中的ID
            @Valid @RequestBody KnowledgeUpdateDTO updateDTO) {

        KnowledgeBase updatedKnowledge = knowledgeService.updateKnowledge(id, updateDTO);

        return ResponseEntity.ok(R.success("更新成功", updatedKnowledge));
    }

    /**
     * 删除知识条目接口
     */
    @Operation(summary = "删除知识条目", description = "根据ID永久删除一条知识记录。")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @DeleteMapping("/{id}") // 使用DELETE方法
    public ResponseEntity<Void> deleteKnowledge(@PathVariable Long id) {

        knowledgeService.deleteKnowledge(id);

        // 对于删除成功的操作，返回 HTTP 204 No Content
        // 这表示服务器成功处理了请求，但没有内容需要返回
        return ResponseEntity.noContent().build();
    }
}