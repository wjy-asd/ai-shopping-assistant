import { reactive, watch } from 'vue'

const STORAGE_PREFIX = 'aixiaogou_conversations'
const MEMORY_PREFIX = 'aixiaogou_memoryId'

function currentUserScope() {
  try {
    const user = JSON.parse(localStorage.getItem('aixiaogou_user') || 'null')
    const identity = user?.userId ?? user?.id ?? user?.username
    return identity == null || String(identity).trim() === '' ? 'anonymous' : encodeURIComponent(String(identity))
  } catch {
    return 'anonymous'
  }
}

function scopedKey(prefix, scope) {
  return `${prefix}:${scope}`
}

function loadConversations(scope) {
  try {
    return JSON.parse(localStorage.getItem(scopedKey(STORAGE_PREFIX, scope))) || {}
  } catch {
    return {}
  }
}

function loadMemoryId(scope) {
  return localStorage.getItem(scopedKey(MEMORY_PREFIX, scope)) || '1'
}

let activeScope = currentUserScope()

export const chatState = reactive({
  currentId: '1',
  conversations: {},
  messages: []
})

export function initializeChatForCurrentUser() {
  activeScope = currentUserScope()
  chatState.currentId = loadMemoryId(activeScope)
  chatState.conversations = loadConversations(activeScope)
  if (!chatState.conversations[chatState.currentId]) {
    chatState.conversations[chatState.currentId] = []
  }
  chatState.messages = chatState.conversations[chatState.currentId]
  return chatState.currentId
}

initializeChatForCurrentUser()

// 任何会话消息变化都自动写回 localStorage
watch(
  () => chatState.conversations,
  (val) => {
    try {
      localStorage.setItem(scopedKey(STORAGE_PREFIX, activeScope), JSON.stringify(val))
    } catch {
      // 存储空间不足时不影响当前会话。
    }
  },
  { deep: true }
)

// 切换到指定会话：不丢历史，显示该会话之前的对话
export function switchConversation(id) {
  chatState.currentId = String(id)
  localStorage.setItem(scopedKey(MEMORY_PREFIX, activeScope), chatState.currentId)
  if (!chatState.conversations[chatState.currentId]) {
    chatState.conversations[chatState.currentId] = []
  }
  chatState.messages = chatState.conversations[chatState.currentId]
}

// 新会话：由调用方传入新的 memoryId（通常是时间戳），建一个空桶
export function startNewConversation(id) {
  chatState.currentId = String(id)
  localStorage.setItem(scopedKey(MEMORY_PREFIX, activeScope), chatState.currentId)
  chatState.conversations[chatState.currentId] = []
  chatState.messages = chatState.conversations[chatState.currentId]
}
