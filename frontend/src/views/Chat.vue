<script setup>
import { ref, nextTick, onMounted } from 'vue'
import { chat, executeAiConfirmation, rejectAiConfirmation } from '../api'
import { bumpCart } from '../store/app'
import { chatState, initializeChatForCurrentUser, switchConversation, startNewConversation } from '../store/chat'
import { marked } from 'marked'
import DOMPurify from 'dompurify'

// 当前输入内容
const input = ref('')
// 是否正在等待 AI 回复
const loading = ref(false)
// 聊天区域 DOM 引用
const chatBodyRef = ref(null)
// 安全挑战仅保存在组件内存，不进入聊天历史或 localStorage。
const pendingConfirmation = ref(null)
const confirmationLoading = ref(false)

// AI 回复可能包含商品 Markdown 表格；先解析，再由 DOMPurify 清理，禁止原始 HTML/XSS 进入 v-html。
function renderAssistantMessage(content) {
  const markdown = stripDecorativeEmoji(typeof content === 'string' ? content : String(content ?? ''))
  return DOMPurify.sanitize(marked.parse(markdown, { breaks: true }), {
    USE_PROFILES: { html: true },
    FORBID_TAGS: ['style', 'form', 'iframe', 'object', 'embed'],
    FORBID_ATTR: ['style']
  })
}

// 防止模型历史消息或旧缓存中的装饰性 emoji 继续显示。
function stripDecorativeEmoji(text) {
  return text
    .replace(/[\u{1F000}-\u{1FAFF}\u{2300}-\u{23FF}\u{2600}-\u{27BF}\u{2B00}-\u{2BFF}\uFE0F\u20E3]/gu, '')
    .replace(/\u200D/gu, '')
}

// 会话ID（memoryId）：持久化到本地，点"新会话"时换新ID，模拟不同用户/会话
const memoryId = ref('1')
// 按当前模式调用后端 AI 接口（融合后的统一智能客服入口）
async function sendMessage() {
  const text = input.value.trim()
  if (!text || loading.value) return

  chatState.messages.push({ role: 'user', content: text })
  input.value = ''
  loading.value = true
  await scrollToBottom()

  try {
    const payload = { memoryId: String(memoryId.value), message: text }
    // 统一走多轮客服：带记忆、会话隔离、工具调用（搜索/加购/物流/知识检索全自动触发）
    const data = await chat(payload)
    const message = typeof data === 'string' ? data : data?.message
    chatState.messages.push({ role: 'assistant', content: stripDecorativeEmoji(message || '') })
    pendingConfirmation.value = typeof data === 'object' ? (data?.confirmation || null) : null
    // AI 可能执行了加入购物车等操作，通知购物车页面刷新
    bumpCart()
  } catch (e) {
    chatState.messages.push({
      role: 'assistant',
      content: '请求失败：' + (e?.message || '请确认后端服务已启动')
    })
  } finally {
    loading.value = false
    await scrollToBottom()
  }
}

function money(value) {
  const number = Number(value)
  return Number.isFinite(number) ? number.toFixed(2) : String(value ?? '')
}

async function executeConfirmation() {
  const confirmation = pendingConfirmation.value
  if (!confirmation || confirmationLoading.value) return
  confirmationLoading.value = true
  try {
    const result = await executeAiConfirmation(confirmation.challengeId, {
      memoryId: String(memoryId.value),
      nonce: confirmation.nonce
    })
    const ref = result?.data?.orderNo || result?.data?.paymentNo
    chatState.messages.push({
      role: 'assistant',
      content: `${result?.message || '操作完成'}${ref ? `：${ref}` : ''}${result?.idempotentReplay ? '（已返回原执行结果）' : ''}`
    })
    pendingConfirmation.value = null
    bumpCart()
  } catch (e) {
    chatState.messages.push({
      role: 'assistant',
      content: '确认失败：' + (e?.message || '挑战已过期或交易信息已变化，请重新申请')
    })
  } finally {
    confirmationLoading.value = false
    await scrollToBottom()
  }
}

async function rejectConfirmation() {
  const confirmation = pendingConfirmation.value
  if (!confirmation || confirmationLoading.value) return
  confirmationLoading.value = true
  try {
    await rejectAiConfirmation(confirmation.challengeId, {
      memoryId: String(memoryId.value),
      nonce: confirmation.nonce
    })
    chatState.messages.push({ role: 'assistant', content: '已取消本次确认操作。' })
    pendingConfirmation.value = null
  } catch (e) {
    chatState.messages.push({ role: 'assistant', content: '取消确认失败：' + (e?.message || '请稍后重试') })
  } finally {
    confirmationLoading.value = false
  }
}

// 开始一个新会话：换新的会话ID并建一个空对话
function resetChat() {
  memoryId.value = String(Date.now())
  startNewConversation(memoryId.value)
}

// 自动滚动到底部
async function scrollToBottom() {
  await nextTick()
  if (chatBodyRef.value) {
    chatBodyRef.value.scrollTop = chatBodyRef.value.scrollHeight
  }
}

// 初始化：按本地保存的 memoryId 载入对应会话的历史消息
onMounted(() => {
  memoryId.value = initializeChatForCurrentUser()
  switchConversation(memoryId.value)
})
</script>

<template>
  <div class="chat-page">
    <el-card class="chat-card" shadow="never">
      <template #header>
        <div class="chat-header">
          <span>在线客服</span>
          <div class="header-tools">
            <span class="user-label">当前登录用户会话</span>
            <el-button size="small" type="info" plain @click="resetChat">新会话</el-button>
          </div>
        </div>
      </template>

      <div ref="chatBodyRef" class="chat-body">
        <el-empty
          v-if="chatState.messages.length === 0"
          description="您好，我是电商智能购物助手，可以帮你找商品、加入购物车、查物流和推荐商品。"
        />
        <div v-for="(msg, index) in chatState.messages" :key="index" class="message-row" :class="msg.role">
          <div v-if="msg.role === 'assistant'" class="message-bubble assistant-markdown" v-html="renderAssistantMessage(msg.content)"></div>
          <div v-else class="message-bubble">{{ msg.content }}</div>
        </div>
        <div v-if="loading" class="message-row assistant">
          <div class="message-bubble typing">正在处理...</div>
        </div>
        <el-card v-if="pendingConfirmation" class="confirmation-card" shadow="never">
          <template #header>
            <strong>{{ pendingConfirmation.title }}</strong>
          </template>
          <div v-if="pendingConfirmation.summary?.items?.length" class="confirmation-items">
            <div v-for="item in pendingConfirmation.summary.items" :key="`${item.cartId}-${item.productId}`" class="confirmation-item">
              <span>{{ item.productName }}</span>
              <span>{{ item.quantity }} × ¥{{ money(item.unitPrice) }}</span>
              <span>¥{{ money(item.subtotal) }}</span>
            </div>
          </div>
          <div v-if="pendingConfirmation.summary?.orderNo">订单：{{ pendingConfirmation.summary.orderNo }}</div>
          <div v-if="pendingConfirmation.summary?.paymentNo">支付单：{{ pendingConfirmation.summary.paymentNo }}</div>
          <div class="confirmation-total">
            确认金额：¥{{ money(pendingConfirmation.summary?.totalAmount) }}
          </div>
          <div class="confirmation-actions">
            <el-button :disabled="confirmationLoading" @click="rejectConfirmation">取消</el-button>
            <el-button type="danger" :loading="confirmationLoading" @click="executeConfirmation">确认执行</el-button>
          </div>
        </el-card>
      </div>

      <div class="chat-input">
        <el-input
          v-model="input"
          type="textarea"
          :rows="3"
          placeholder="例如：我想买一双运动鞋，有什么推荐吗？（Enter 发送，Shift+Enter 换行）"
          @keydown.enter.exact.prevent="sendMessage"
        />
        <el-button type="primary" :loading="loading" @click="sendMessage">发送</el-button>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.chat-page {
  height: calc(100vh - 40px);
}

.chat-card {
  height: 100%;
  display: flex;
  flex-direction: column;
}

.chat-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 16px;
  font-weight: 600;
  gap: 12px;
  flex-wrap: wrap;
}

.header-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 400;
  flex-wrap: wrap;
}

.user-label {
  font-size: 13px;
  color: #909399;
}

.chat-body {
  flex: 1;
  overflow-y: auto;
  padding: 12px;
  background: #fff;
}

.message-row {
  display: flex;
  margin-bottom: 12px;
}

.message-row.user {
  justify-content: flex-end;
}

.message-row.assistant {
  justify-content: flex-start;
}

.message-bubble {
  max-width: 78%;
  padding: 10px 14px;
  border-radius: 8px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

.user .message-bubble {
  background: #ff6a00;
  color: #fff;
}

.assistant .message-bubble {
  background: #f0f2f5;
  color: #303133;
}

.assistant-markdown :deep(p) {
  margin: 0 0 8px;
}

.assistant-markdown :deep(p:last-child) {
  margin-bottom: 0;
}

.assistant-markdown :deep(table) {
  width: 100%;
  border-collapse: collapse;
  margin: 8px 0;
  font-size: 13px;
}

.assistant-markdown :deep(th),
.assistant-markdown :deep(td) {
  border: 1px solid #dcdfe6;
  padding: 6px 8px;
  text-align: left;
}

.assistant-markdown :deep(th) {
  background: #e9edf3;
}

.typing {
  color: #909399;
  font-style: italic;
}

.confirmation-card {
  margin: 8px 0 14px;
  border-color: #e6a23c;
}

.confirmation-items {
  display: grid;
  gap: 6px;
  margin-bottom: 10px;
}

.confirmation-item {
  display: grid;
  grid-template-columns: minmax(120px, 1fr) auto auto;
  gap: 12px;
}

.confirmation-total {
  margin-top: 10px;
  font-weight: 600;
}

.confirmation-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}

.chat-input {
  display: flex;
  gap: 8px;
  padding: 12px;
  align-items: flex-end;
}

.chat-input .el-textarea {
  flex: 1;
}
</style>
