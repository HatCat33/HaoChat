package com.haochat.mobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentCenterPresentationTest {
    @Test fun actionsRemainPermissionSpecific() {
        val readOnly=DocumentCenterItemUi("1","制度","HAOCHAT_RICH_TEXT",2,"INTERNAL","我的",false,false,true,false,false,false)
        assertEquals("预览",documentPrimaryAction(readOnly))
        assertEquals("恢复",documentPrimaryAction(readOnly.copy(deleted=true,canRestore=true)))
    }
    @Test fun nativeFormatsValidateStructure() {
        assertNull(validateNativeDocument(NativeDocumentEditorState(null,"文档",NativeDocumentKind.HAOCHAT_RICH_TEXT,1,blocks=listOf("内容"))))
        assertEquals("表格行列结构不一致",validateNativeDocument(NativeDocumentEditorState(null,"表",NativeDocumentKind.HAOCHAT_TABLE,1,columns=listOf("A","B"),rows=listOf(listOf("1")))))
    }
    @Test fun basicTableTextRoundTripsWithoutInventingOfficeSemantics() {
        val text=tableEditorText(listOf("姓名","部门"),listOf(listOf("小林","研发"),listOf("小周","财务")))
        val parsed=parseTableEditorText(text)
        assertEquals(listOf("姓名","部门"),parsed.first)
        assertEquals(listOf(listOf("小林","研发"),listOf("小周","财务")),parsed.second)
    }
    @Test fun scopedViewsAndAuthorizedSearchRequireServerInputs() {
        assertEquals("请先选择一个服务端授权范围",
            documentCenterGuidance(DocumentCenterView.GROUP, null, ""))
        assertEquals("请先选择一个服务端授权范围",
            documentCenterGuidance(DocumentCenterView.BUSINESS_SPACE, null, ""))
        assertEquals("请输入至少 2 个字符进行服务端授权搜索",
            documentCenterGuidance(DocumentCenterView.SEARCH, null, "一"))
        assertNull(documentCenterGuidance(DocumentCenterView.SEARCH, null, "制度"))
        assertTrue(DocumentCenterView.entries.contains(DocumentCenterView.SEARCH))
    }
    @Test fun emptyFeedbackDistinguishesSearchAndTrash() {
        assertEquals("没有找到你有权访问的文档", documentCenterEmptyMessage(DocumentCenterView.SEARCH))
        assertEquals("回收站暂无可恢复文档", documentCenterEmptyMessage(DocumentCenterView.TRASH))
    }
}
