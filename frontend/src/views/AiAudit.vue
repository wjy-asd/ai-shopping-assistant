<script setup>
import { ref, onMounted } from 'vue'
import { getAiAudit } from '../api'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)
const toolName = ref('')
const success = ref('')

function formatTime(value) { return value ? String(value).replace('T', ' ').substring(0, 19) : '—' }
async function load() {
  loading.value = true
  try {
    const result = await getAiAudit({ page: page.value, size: size.value, toolName: toolName.value || undefined, success: success.value === '' ? undefined : success.value })
    rows.value = result.records || []
    total.value = result.total || 0
  } finally { loading.value = false }
}
function search() { page.value = 1; load() }
onMounted(load)
</script>

<template>
  <el-card shadow="never">
    <template #header><div class="header"><span>AI Tool 调用记录</span><el-button size="small" @click="load">刷新</el-button></div></template>
    <div class="filters">
      <el-input v-model="toolName" placeholder="Tool 名称，可选" clearable style="width: 220px" />
      <el-select v-model="success" placeholder="调用结果" clearable style="width: 140px">
        <el-option label="成功" value="true" /><el-option label="失败" value="false" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="rows" v-loading="loading" border>
      <el-table-column prop="createdAt" label="时间" width="170"><template #default="{ row }">{{ formatTime(row.createdAt) }}</template></el-table-column>
      <el-table-column prop="toolName" label="Tool" width="180" />
      <el-table-column prop="success" label="结果" width="90"><template #default="{ row }"><el-tag :type="row.success ? 'success' : 'danger'">{{ row.success ? '成功' : '失败' }}</el-tag></template></el-table-column>
      <el-table-column prop="durationMs" label="耗时(ms)" width="100" />
      <el-table-column prop="traceId" label="traceId" min-width="220" />
      <el-table-column prop="inputSummary" label="输入摘要" min-width="220" show-overflow-tooltip />
      <el-table-column prop="resultSummary" label="结果摘要" min-width="220" show-overflow-tooltip />
    </el-table>
    <el-pagination v-model:current-page="page" v-model:page-size="size" layout="total, prev, pager, next" :total="total" @current-change="load" />
  </el-card>
</template>

<style scoped>
.header,.filters { display:flex; align-items:center; gap:12px; }
.header { justify-content:space-between; }
.filters { margin-bottom:16px; }
.el-pagination { margin-top:16px; justify-content:flex-end; }
</style>
