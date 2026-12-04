import assert from 'node:assert/strict'
import test from 'node:test'
import { nextTick } from 'vue'

class MemoryStorage {
  constructor() {
    this.data = new Map()
  }

  getItem(key) {
    return this.data.has(key) ? this.data.get(key) : null
  }

  setItem(key, value) {
    this.data.set(key, String(value))
  }

  removeItem(key) {
    this.data.delete(key)
  }
}

globalThis.localStorage = new MemoryStorage()
localStorage.setItem('aixiaogou_user', JSON.stringify({ userId: 1001, username: 'alice' }))

const chat = await import('../src/store/chat.js')

test('聊天记录和当前会话按登录用户隔离', async () => {
  chat.initializeChatForCurrentUser()
  chat.startNewConversation('alice-session')
  chat.chatState.messages.push({ role: 'user', content: 'Alice 私有消息' })
  await nextTick()

  localStorage.setItem('aixiaogou_user', JSON.stringify({ userId: 1002, username: 'bob' }))
  assert.equal(chat.initializeChatForCurrentUser(), '1')
  assert.deepEqual(chat.chatState.messages, [])
  chat.startNewConversation('bob-session')
  chat.chatState.messages.push({ role: 'user', content: 'Bob 私有消息' })
  await nextTick()

  localStorage.setItem('aixiaogou_user', JSON.stringify({ userId: 1001, username: 'alice' }))
  assert.equal(chat.initializeChatForCurrentUser(), 'alice-session')
  assert.deepEqual(chat.chatState.messages, [{ role: 'user', content: 'Alice 私有消息' }])
  assert.equal(localStorage.getItem('aixiaogou_memoryId'), null)
  assert.equal(localStorage.getItem('aixiaogou_conversations'), null)
})
