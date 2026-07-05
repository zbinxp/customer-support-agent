# KB Document Reupload — 设计文档

## 概述

为 KB 管理系统添加"重新上传覆盖文档"功能，支持用户在已有文档的基础上上传新文件，自动删除旧内容并重新分块和向量化。

## 后端 API

### 新增端点

```
POST /api/knowledge-bases/{knowledgeBaseId}/documents/{documentId}/reupload
Content-Type: multipart/form-data
```

#### 请求参数

| 参数 | 类型 | 必填 | 默认值 | 说明 |
|------|------|------|--------|------|
| `tenantId` | string | 是 | — | 租户 ID |
| `file` | file | 是 | — | 新文件（PDF/Word/Markdown/Text） |
| `chunkSize` | int | 否 | 120 | 分块大小 |
| `overlap` | int | 否 | 20 | 重叠字数 |
| `autoEmbed` | boolean | 否 | true | 是否自动向量化 |
| `metadataJson` | string | 否 | null | 新的元数据 JSON |

#### 响应

复用 `DocumentIngestionResult`：

```json
{
  "ingestion": { ... },
  "document": { ... },
  "chunks": [ ... ]
}
```

#### 请求参数 — `metadataJson` 语义

| 参数 | 行为 |
|------|------|
| `metadataJson` 提供 | **替换** `knowledge_document` 的 `metadata` 为传入的 JSON 对象（不合并）。同时写入新 `document_ingestion` 记录的 metadata |
| `metadataJson` 省略/null | 保持 `knowledge_document` 原有 metadata 不变。新 `document_ingestion` 的 metadata 为 `{}` |

#### 异常

| HTTP 状态 | 场景 |
|-----------|------|
| 404 | documentId 不存在或不属于该 knowledgeBaseId |
| 400 | 文件类型不支持、提取文本为空 |

### 实现逻辑 (`DocumentIngestionService.reuploadAndIngest()`)

采用"先建后删"策略，确保任何步骤失败都不会损坏原有文档。核心思路是重用现有 `uploadAndIngest()` 的内部步骤（文本提取、分块、向量化），但在保存新数据之前先创建 `DocumentIngestion` 记录：

1. 校验 `documentId` 存在且属于指定的 `knowledgeBaseId`
2. 查询该文档最新一次成功 ingestion 的 `storagePath`（从 `document_ingestion` 表获取，按 `created_at` 降序取最新一条）
3. **创建新的 `DocumentIngestion` 记录**（`document_id` 指向已有文档），状态 `UPLOADING`。新的 ingestion ID 将用于步骤 4 的文件存储路径
4. 保存新文件到存储（若失败 → 更新 ingestion 为 `FAILED`，原文档不受影响）
5. 提取文本（若失败 → 删除新文件，更新 ingestion 为 `FAILED`，返回错误）
6. 分块并保存新 chunks 到 DB。更新 ingestion 状态（若失败 → 删除新文件，更新 ingestion 为 `FAILED`。此时旧 chunks 和旧文件仍完整保留）
7. 若 `autoEmbed=true`，为新 chunks 生成向量。更新 ingestion 状态（若失败 → chunks 保持 `PENDING` 状态，用户可通过现有"Embed Chunks"功能补做。不会破坏已有数据）
8. **此时新数据全部就绪，开始清理旧数据：** 调用 `DocumentFileStorage.delete(storedFile)` 删除旧文件 → 调用 `chunkStore.deleteByDocumentId(documentId)` 删除旧 chunks
9. 若 `metadataJson` 提供了值，更新 `knowledge_document` 的 `metadata` 字段
10. 更新 `knowledge_document` 的 `updated_at` 时间戳
11. 标记新 ingestion 为 `READY`
12. 返回 `DocumentIngestionResult`（包含新 ingestion 记录、文档信息和 chunks）

**总结：** 步骤 4-7 失败 → 原文档完全不受影响（旧 data 仍在原位置）。步骤 8 开始清理旧数据时，新数据已全部就绪，服务不会出现无数据状态。步骤 8 之后的失败（更新时间戳/标记 READY）不影响数据完整性。

### 数据模型说明

- **`storagePath`** 字段位于 `document_ingestion` 表（列名 `storage_path`），不在 `knowledge_document` 表
- 格式：`local-upload://{tenantId}/{knowledgeBaseId}/{ingestionId}/{originalFileName}`
- 文件系统实际路径：`rootDirectory/{tenantId}/{knowledgeBaseId}/{ingestionId}/{originalFileName}`
- `StoredDocumentFile` 已有 `path`（`java.nio.file.Path`）和 `storageUri` 字段，可直接用于文件删除

### 新增 / 重用的 Store 方法

| Store | 方法 | SQL / 说明 |
|-------|------|-----------|
| `JdbcDocumentChunkStore` | **新增** `deleteByDocumentId(documentId)` | `DELETE FROM document_chunk WHERE document_id = ?` |
| `JdbcKnowledgeDocumentStore` | **已存在** `findById(id)` | `SELECT ... FROM knowledge_document WHERE id = ?` |
| `JdbcKnowledgeDocumentStore` | **新增** `updateTimestamp(documentId)` | `UPDATE knowledge_document SET updated_at = NOW() WHERE id = ?` |
| `JdbcDocumentIngestionStore` | **已存在** `save(ingestion)` | 创建新的 ingestion 记录（reused from existing pattern） |
| `JdbcDocumentIngestionStore` | **新增** `findByDocumentId(documentId)` | `SELECT ... FROM document_ingestion WHERE document_id = ? ORDER BY created_at DESC` → 取最新一条获取旧文件的 `storagePath` |
| `DocumentFileStorage` | **新增** `delete(StoredDocumentFile)` | 通过 `StoredDocumentFile.path` 删除文件系统上的文件 |

### 涉及文件

| 文件 | 改动 |
|------|------|
| `KnowledgeBaseController.java` | +1 endpoint `reuploadDocument` |
| `DocumentIngestionService.java` | +1 方法 `reuploadAndIngest()` |
| `DocumentChunkStore.java` | +1 接口方法 `deleteByDocumentId()` |
| `JdbcDocumentChunkStore.java` | +1 实现方法 `deleteByDocumentId()` |
| `DocumentIngestionStore.java` | +1 接口方法 `findByDocumentId()` |
| `JdbcDocumentIngestionStore.java` | +1 实现方法 `findByDocumentId()` |
| `KnowledgeDocumentStore.java` | +1 接口方法 `updateTimestamp()`（`findById()` 已存在） |
| `JdbcKnowledgeDocumentStore.java` | +1 实现方法 `updateTimestamp()` |
| `DocumentFileStorage.java` | +1 方法 `delete(StoredDocumentFile)` |

## 前端改动

### 文档列表内联更新按钮

在现有 `DocumentList` 组件的每行文档操作区添加 "更新" 按钮。点击时：

1. 设置 `reuploadDocumentId` 状态
2. 原上传表单切换为"覆盖上传"模式
3. 用户选择新文件后调用新 API

### 前端新增函数

`src/api.ts` 新增：

```typescript
export async function reuploadKnowledgeDocument(
  knowledgeBaseId: string,
  documentId: string,
  input: {
    tenantId: string;
    file: File;
    chunkSize?: number;
    overlap?: number;
    metadataJson?: string;
    autoEmbed?: boolean;
  }
): Promise<DocumentIngestionResult> {
  const formData = new FormData();
  formData.append('tenantId', input.tenantId);
  formData.append('file', input.file);
  if (input.chunkSize !== undefined) formData.append('chunkSize', String(input.chunkSize));
  if (input.overlap !== undefined) formData.append('overlap', String(input.overlap));
  if (input.metadataJson?.trim()) formData.append('metadataJson', input.metadataJson);
  formData.append('autoEmbed', String(input.autoEmbed ?? true));

  const response = await http.post<DocumentIngestionResult>(
    `/api/knowledge-bases/${knowledgeBaseId}/documents/${documentId}/reupload`,
    formData
  );
  return response.data;
}
```

### 前端组件改动

`App.tsx` — `KnowledgeBasePage` / `DocumentsTab`：
- 新增状态：`reuploadDocumentId`
- 上传表单增加"覆盖上传"模式检测
- 切换为覆盖模式时表单标题和按钮文案变化（"上传文档" → "覆盖上传: {文档标题}"，"Upload Document" → "Upload & Overwrite"）
- 上传成功后刷新 documents、ingestions、chunks
- 取消按钮重置 `reuploadDocumentId` 回到普通上传模式
- **确认对话框（可选增强）：** 首次点击"更新"时弹出确认，提示"此操作将替换当前文档内容并重新分块"，用户确认后才显示文件选择器。当前版本考虑先跳过确认框保持简洁，后续可添加。

### 涉及前端文件

| 文件 | 改动 |
|------|------|
| `src/api.ts` | +1 函数 `reuploadKnowledgeDocument()` |
| `src/App.tsx` | `DocumentsTab` 和父组件增加覆盖上传流程 |

## 未包含（后续迭代）

- 文档删除独立 API
- 文档元数据编辑
- 版本历史
- 批量操作
