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

#### 异常

| HTTP 状态 | 场景 |
|-----------|------|
| 404 | documentId 不存在或不属于该 knowledgeBaseId |
| 400 | 文件类型不支持、提取文本为空 |

### 实现逻辑 (`DocumentIngestionService.reuploadAndIngest()`)

1. 校验 `documentId` 存在且属于指定的 `knowledgeBaseId`
2. 查询旧文档的 `storagePath`，删除文件存储中的旧文件
3. 删除该文档的所有旧 chunks（`document_chunk` 表）
4. 保存新文件到存储
5. 提取文本 → 分块 → 保存新 chunks
6. 如果 `autoEmbed=true`，生成向量
7. 更新 `knowledge_document` 的 `updated_at`
8. 返回 `DocumentIngestionResult`

### 新增 Store 方法

| Store | 方法 | SQL |
|-------|------|-----|
| `JdbcDocumentChunkStore` | `deleteByDocumentId(documentId)` | `DELETE FROM document_chunk WHERE document_id = ?` |
| `JdbcKnowledgeDocumentStore` | `findById(id)` | `SELECT ... FROM knowledge_document WHERE id = ?` |
| `JdbcKnowledgeDocumentStore` | `updateTimestamp(documentId)` | `UPDATE knowledge_document SET updated_at = NOW() WHERE id = ?` |
| `DocumentFileStorage` | `delete(storagePath)` | 删除文件系统中的文件 |

### 涉及文件

| 文件 | 改动 |
|------|------|
| `KnowledgeBaseController.java` | +1 endpoint `reuploadDocument` |
| `DocumentIngestionService.java` | +1 方法 `reuploadAndIngest()` |
| `DocumentChunkStore.java` | +1 接口方法 `deleteByDocumentId()` |
| `JdbcDocumentChunkStore.java` | +1 实现方法 `deleteByDocumentId()` |
| `KnowledgeDocumentStore.java` | +2 接口方法 `findById()`, `updateTimestamp()` |
| `JdbcKnowledgeDocumentStore.java` | +2 实现方法 |
| `DocumentFileStorage.java` | +1 接口方法 `delete()` |
| `StoredDocumentFile.java` | 可能需要添加 `storagePath` 字段 |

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
- 上传成功后刷新 documents、ingestions、chunks
- 取消按钮重置状态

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
