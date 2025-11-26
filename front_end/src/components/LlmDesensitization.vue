<script setup>
import { ref, reactive, onMounted } from 'vue'

// API基础URL - 后端服务已启动在8081端口
const API_BASE_URL = 'http://localhost:8080';

// LLM提供商选择
const llmProvider = ref('DEEPSEEK')
const providers = [
  { value: 'DEEPSEEK', label: 'DeepSeek', icon: '🟢' },
  { value: 'DOUBAO', label: '豆包', icon: '🟡' },
  { value: 'QWEN', label: '通义千问', icon: '🟣' },
  { value: 'KIMI', label: 'Kimi', icon: '🟤' },
  { value: 'HUNYUAN', label: '腾讯混元', icon: '🟠' },
]

// 脱敏策略选择
const desensitizationStrategy = ref('MASKED')
const strategies = [
  { 
    value: 'MASKED', 
    label: '标识替换脱敏', 
    description: '使用[PHONE]、[EMAIL]等标识替换敏感信息',
    icon: '🔒',
    example: '手机号会变成[PHONE]，邮箱会变成[EMAIL]'
  },
  { 
    value: 'PARTIAL', 
    label: '部分保留脱敏', 
    description: '保留部分原始信息，其余部分用*替换',
    icon: '🔍',
    example: '手机号会变成138****8888，身份证会变成1101**********1234'
  },
  {
    value: 'GENERALIZATION',
    label: '语义泛化脱敏',
    description: '将具体值替换为类别标签，如“手机号码”“身份证号”',
    icon: '🏷️',
    example: '13812345678 → 手机号码，张三身份证 → 身份证号'
  },
  {
    value: 'SEMANTIC',
    label: '语义替换脱敏',
    description: '以词库近义词或语义词替换敏感文本片段，提升自然度',
    icon: '🗣️',
    example: '地址细节替换为同义表达，减少精确定位风险'
  }
]

// 表单数据
const formData = reactive({
  prompt: '',
  customParams: '',
  sessionId: Date.now().toString()
})
const selectedFile = ref(null)
const selectedFileName = ref('')
const selectedFileType = ref('')
const extractedContent = ref('')
const fileLoading = ref(false)

function inferDataType(name) {
  if (!name || !name.includes('.')) return 'BINARY'
  const ext = name.toLowerCase().split('.').pop()
  if (ext === 'txt') return 'TEXT'
  if (ext === 'json') return 'JSON'
  if (['jpg','jpeg','png','gif','bmp'].includes(ext)) return 'IMAGE'
  if (['mp3','wav','flac'].includes(ext)) return 'AUDIO'
  if (ext === 'pdf') return 'PDF'
  if (ext === 'doc' || ext === 'docx') return 'DOC'
  if (ext === 'xls' || ext === 'xlsx') return 'EXCEL'
  return 'BINARY'
}

function onFileChange(e) {
  const f = e.target.files && e.target.files[0]
  if (!f) return
  selectedFile.value = f
  selectedFileName.value = f.name
  selectedFileType.value = inferDataType(f.name)
  extractedContent.value = ''
}

function removeFile() {
  selectedFile.value = null
  selectedFileName.value = ''
  selectedFileType.value = ''
  extractedContent.value = ''
}

async function extractFileContent() {
  if (!selectedFile.value) return ''
  fileLoading.value = true
  try {
    const fd = new FormData()
    fd.append('file', selectedFile.value)
    fd.append('dataType', selectedFileType.value)
    fd.append('language', 'zh')
    const mapped = mapStrategyToBackend(desensitizationStrategy.value)
    if (mapped) fd.append('strategy', mapped)
    const resp = await fetch(`${API_BASE_URL}/desensitize/binary`, { method: 'POST', body: fd })
    if (!resp.ok) throw new Error(`文件解析失败: ${resp.status}`)
    const data = await resp.json()
    const text = data?.originalContent || ''
    extractedContent.value = text
    return text
  } finally {
    fileLoading.value = false
  }
}

// 状态管理
const loading = ref(false)
const error = ref('')
const results = ref(null)
const detectedEntities = ref([])
const processingStep = ref('')

// 步骤描述
const stepDescriptions = {
  DETECTING: '正在检测敏感信息...',
  DESENSITIZING: '正在执行脱敏处理...',
  CALLING_LLM: '正在调用大语言模型...',
  COMPLETED: '处理完成'
}

// 处理LLM请求（带脱敏）
async function processWithDesensitization() {
  if (!formData.prompt.trim()) {
    error.value = '请输入要发送给LLM的内容'
    return
  }
  
  // 重置状态
  loading.value = true
  error.value = ''
  results.value = null
  detectedEntities.value = []
  
  try {
    processingStep.value = stepDescriptions.DETECTING
    console.log('开始执行脱敏+LLM处理流程')
    let attachment = ''
    if (selectedFile.value) {
      processingStep.value = '正在解析附件...'
      attachment = await extractFileContent()
      if (attachment && attachment.length > 4000) {
        attachment = attachment.slice(0, 4000) + '\n...[内容已截断]'
      }
    }
    const combinedPrompt = attachment ? `${formData.prompt}\n\n[附件内容]\n${attachment}` : formData.prompt

    // 第一步：先进行脱敏处理
    processingStep.value = stepDescriptions.DESENSITIZING
    const desensitizeResponse = await fetch(`${API_BASE_URL}/desensitize/text`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        content: combinedPrompt,
        strategy: mapStrategyToBackend(desensitizationStrategy.value)
      })
    })
    
    if (!desensitizeResponse.ok) {
      throw new Error(`脱敏服务请求失败: ${desensitizeResponse.status}`)
    }
    
    const desensitizeData = await desensitizeResponse.json()
    detectedEntities.value = desensitizeData.detectedEntities || []
    
    // 第二步：调用LLM服务
    processingStep.value = stepDescriptions.CALLING_LLM
    console.log(`调用${llmProvider.value}服务，使用脱敏后的提示词`)
    
    let llmParams = {}
    try {
      if (formData.customParams.trim()) {
        llmParams = JSON.parse(formData.customParams)
      }
    } catch (parseError) {
      console.warn('自定义参数解析失败，使用默认参数', parseError)
    }
    
    const llmResponse = await fetch(`${API_BASE_URL}/api/llm/proxy`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        provider: llmProvider.value,
        prompt: desensitizeData.desensitizedContent,
        sessionId: formData.sessionId,
        parameters: llmParams
      })
    })
    
    if (!llmResponse.ok) {
      throw new Error(`LLM服务请求失败: ${llmResponse.status}`)
    }
    
    const llmData = await llmResponse.json()
    
    // 组合结果
    results.value = {
      originalPrompt: combinedPrompt,
      desensitizedPrompt: desensitizeData.desensitizedContent,
      llmProvider: llmProvider.value,
      llmResponse: llmData,
      processingTime: {
        desensitization: desensitizeData.processingTime || 0,
        llm: llmData.processingTime || 0
      }
    }
    
    processingStep.value = stepDescriptions.COMPLETED
    console.log('脱敏+LLM处理流程完成')
    
  } catch (err) {
    console.error('处理过程中发生错误:', err)
    error.value = `处理失败: ${err.message}`
  } finally {
    loading.value = false
  }
}

// 复制内容到剪贴板
async function copyToClipboard(text, label) {
  try {
    await navigator.clipboard.writeText(text)
    // 可以添加一个toast提示
    console.log(`${label}已复制到剪贴板`)
  } catch (err) {
    console.error('复制失败:', err)
  }
}

// 清除所有内容
function clearAll() {
  formData.prompt = ''
  formData.customParams = ''
  results.value = null
  detectedEntities.value = []
  error.value = ''
  processingStep.value = ''
  removeFile()
}

// 获取当前选择的策略信息
function getCurrentStrategy() {
  return strategies.find(s => s.value === desensitizationStrategy.value) || strategies[0]
}

// 获取当前选择的提供商信息
function getCurrentProvider() {
  return providers.find(p => p.value === llmProvider.value) || providers[0]
}

// 文本格式化：将转义的换行/制表符还原为真实字符
const formatText = (text) => {
  const s = text ?? ''
  return s
    .replaceAll('\\r\\n', '\n')
    .replaceAll('\\n', '\n')
    .replaceAll('\\t', '\t')
}

// 提取并格式化要展示的LLM文本
const getLlmText = () => {
  const r = results.value?.llmResponse
  if (!r) return ''
  if (r.success === false) {
    const msg = r.errorMessage ?? 'LLM服务调用失败'
    return formatText(msg)
  }
  const text = r.desensitizedResponse ?? r.originalResponse ?? r.content ?? ''
  return formatText(text)
}

// 前端策略值映射为后端策略名
function mapStrategyToBackend(val) {
  switch (val) {
    case 'MASKED':
      return 'maskDesensitizationStrategy'
    case 'PARTIAL':
      return 'partialDesensitizationStrategy'
    case 'GENERALIZATION':
      return 'generalizationDesensitizationStrategy'
    case 'SEMANTIC':
      return 'semanticDesensitizationStrategy'
    case 'AUTO':
    default:
      return undefined
  }
}
</script>

<template>
  <div class="llm-desensitization">
    <h2 class="title">🔐 LLM智能脱敏助手</h2>
    <p class="subtitle">安全地与大语言模型交互，保护您的敏感信息</p>
    
    <!-- 输入区域 -->
    <div class="input-section">
      <!-- 配置选择 -->
      <div class="config-row">
        <!-- LLM提供商选择 -->
        <div class="config-group">
          <label for="provider-select">选择LLM服务:</label>
          <div class="provider-select-container">
            <select id="provider-select" v-model="llmProvider" class="provider-select">
              <option v-for="provider in providers" :key="provider.value" :value="provider.value">
                {{ provider.icon }} {{ provider.label }}
              </option>
            </select>
          </div>
        </div>
        
        <!-- 脱敏策略选择 -->
        <div class="config-group">
          <label for="strategy-select">脱敏策略:</label>
          <div class="strategy-select-container">
            <select id="strategy-select" v-model="desensitizationStrategy" class="strategy-select">
              <option v-for="strategy in strategies" :key="strategy.value" :value="strategy.value">
                {{ strategy.icon }} {{ strategy.label }}
              </option>
            </select>
          </div>
        </div>
      </div>
      
      <!-- 策略说明 -->
      <div class="strategy-info" v-if="getCurrentStrategy()">
        <div class="strategy-header">
          <span class="strategy-icon">{{ getCurrentStrategy().icon }}</span>
          <span class="strategy-name">{{ getCurrentStrategy().label }}</span>
        </div>
        <p class="strategy-description">{{ getCurrentStrategy().description }}</p>
        <small class="strategy-example">示例: {{ getCurrentStrategy().example }}</small>
      </div>
      
      <!-- 提示词输入 -->
      <div class="form-group">
        <label for="prompt-input">输入提示词 (支持敏感信息自动检测和脱敏):</label>
        <textarea 
          id="prompt-input"
          v-model="formData.prompt"
          placeholder="请输入您想发送给LLM的问题或指令，系统会自动检测并脱敏手机号、邮箱、身份证号等敏感信息"
          rows="8"
          class="prompt-textarea"
          :readonly="false"
          :disabled="false"
        ></textarea>
      </div>
      <div class="form-group">
        <label for="file-input">上传文件（可选）：</label>
        <input id="file-input" type="file" accept=".txt,.json,.docx,.xlsx,.pdf" @change="onFileChange" />
        <div v-if="selectedFileName" class="file-info">
          <span class="file-name">{{ selectedFileName }}</span>
          <span class="file-type">{{ selectedFileType }}</span>
          <button class="btn btn-secondary" :disabled="fileLoading" @click="removeFile">移除附件</button>
        </div>
      </div>
      

      
      <!-- 操作按钮 -->
      <div class="action-buttons">
        <button 
          @click="processWithDesensitization" 
          :disabled="loading || fileLoading || !formData.prompt.trim()"
          class="btn btn-primary"
        >
          <span v-if="loading" class="loading-spinner"></span>
          {{ loading ? '处理中...' : '安全发送到' }} {{ getCurrentProvider().label }}
        </button>
        <button 
          @click="clearAll" 
          :disabled="loading"
          class="btn btn-secondary"
        >
          清空
        </button>
      </div>
      
      <!-- 处理状态 -->
      <div v-if="processingStep" class="processing-status">
        <div class="step-indicator"></div>
        {{ processingStep }}
      </div>
      
      <!-- 错误信息 -->
      <div v-if="error" class="error-message">
        ❌ {{ error }}
      </div>
    </div>
    
    <!-- 检测结果展示 -->
    <div v-if="detectedEntities.length > 0" class="detection-results">
      <h3>🔍 检测到的敏感信息</h3>
      <div class="entities-list">
        <div 
          v-for="(entity, index) in detectedEntities" 
          :key="index" 
          class="entity-item"
          :class="`entity-${entity.type.toLowerCase()}`"
        >
          <span class="entity-type">{{ entity.type }}</span>
          <span class="entity-original">{{ entity.originalText }}</span>
          <span class="entity-position">{{ entity.start }}-{{ entity.end }}</span>
        </div>
      </div>
    </div>
    
    <!-- 结果展示区域 -->
    <div v-if="results" class="results-section">
      <h3>📊 处理结果</h3>
      
      <!-- 对比区域 -->
      <div class="comparison-section">
        <!-- 原始提示词 -->
        <div class="comparison-panel original">
          <div class="panel-header">
            <h4>原始提示词</h4>
            <button 
              @click="copyToClipboard(results.originalPrompt, '原始提示词')"
              class="copy-btn"
              title="复制到剪贴板"
            >
              📋
            </button>
          </div>
          <pre class="content-display">{{ formatText(results.originalPrompt) }}</pre>
        </div>
        
        <!-- 脱敏后提示词 -->
        <div class="comparison-panel desensitized">
          <div class="panel-header">
            <h4>脱敏后提示词</h4>
            <button 
              @click="copyToClipboard(results.desensitizedPrompt, '脱敏后提示词')"
              class="copy-btn"
              title="复制到剪贴板"
            >
              📋
            </button>
          </div>
          <pre class="content-display">{{ formatText(results.desensitizedPrompt) }}</pre>
        </div>
      </div>
      
      <!-- LLM响应 -->
      <div class="llm-response-panel">
        <div class="panel-header">
          <h4>{{ getCurrentProvider().icon }} {{ results.llmProvider }} 响应</h4>
          <button 
            @click="copyToClipboard(getLlmText(), 'LLM响应')"
            class="copy-btn"
            title="复制到剪贴板"
          >
            📋
          </button>
        </div>
        <div class="llm-response-content">
          <template v-if="results.llmResponse && results.llmResponse.success">
            <pre>{{ getLlmText() }}</pre>
          </template>
          <template v-else>
            <div class="error-message">❌ {{ getLlmText() }}</div>
          </template>
        </div>
        
        <!-- 性能信息 -->
        <div class="performance-info">
          <small>
            脱敏耗时: {{ results.processingTime.desensitization }}ms | 
            LLM响应耗时: {{ results.processingTime.llm }}ms | 
            总计耗时: {{ results.processingTime.desensitization + results.processingTime.llm }}ms
          </small>
        </div>
      </div>
    </div>
    
    <!-- 特性说明 -->
    <div class="features-section">
      <h3>✨ 功能特性</h3>
      <div class="feature-cards">
        <div class="feature-card">
          <div class="feature-icon">🛡️</div>
          <h4>多重脱敏策略</h4>
          <p>支持智能自动、标识替换、部分保留、语义泛化/替换四种策略，满足不同场景需求</p>
        </div>
        <div class="feature-card">
          <div class="feature-icon">🤖</div>
          <h4>多模型支持</h4>
          <p>无缝集成OpenAI、DeepSeek、Doubao等多种大语言模型服务</p>
        </div>
        <div class="feature-card">
          <div class="feature-icon">🔍</div>
          <h4>敏感信息检测</h4>
          <p>自动识别手机号、邮箱、身份证号等多种敏感信息类型</p>
        </div>
        <div class="feature-card">
          <div class="feature-icon">📊</div>
          <h4>实时对比</h4>
          <p>直观展示原始内容和脱敏后的对比，让您清楚了解保护效果</p>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.llm-desensitization {
  max-width: 1200px;
  margin: 0 auto;
  padding: 20px;
  font-family: system-ui, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
}

.title {
  color: #646cff;
  text-align: center;
  margin-bottom: 10px;
  font-size: 2.5em;
}

.subtitle {
  text-align: center;
  color: #6b7280;
  margin-bottom: 30px;
  font-size: 1.1em;
}

.input-section {
  background: rgba(255, 255, 255, 0.05);
  border-radius: 12px;
  padding: 25px;
  margin-bottom: 30px;
  box-shadow: 0 4px 6px rgba(0, 0, 0, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.1);
}

.config-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  margin-bottom: 20px;
}

@media (max-width: 768px) {
  .config-row {
    grid-template-columns: 1fr;
  }
}

.config-group {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.config-group label {
  font-weight: 600;
  color: #ffffff;
  font-size: 0.9em;
}

.provider-select, .strategy-select {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid #4b5563;
  background: rgba(255, 255, 255, 0.05);
  color: #1e40af;
  font-size: 1em;
  cursor: pointer;
  transition: all 0.3s ease;
}

.provider-select:hover, .strategy-select:hover {
  border-color: #646cff;
}

.strategy-info {
  background: rgba(100, 108, 255, 0.1);
  border: 1px solid rgba(100, 108, 255, 0.2);
  border-radius: 8px;
  padding: 15px;
  margin-bottom: 20px;
  margin-left: auto;
  margin-right: auto;
  width: 80%;
  max-width: 800px;
}

.strategy-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.strategy-icon {
  font-size: 1.5em;
}

.strategy-name {
  font-weight: 600;
  color: #646cff;
}

.strategy-description {
    margin: 0 0 5px 0;
    color: #4b5563;
    font-size: 0.95em;
  }
  .strategy-example {
    color: #6b7280;
    font-style: italic;
}

.form-group {
  margin-bottom: 20px;
}

.form-group label {
  display: block;
  margin-bottom: 8px;
  color: #ffffff;
  font-weight: 600;
}

.optional label {
  font-weight: 600;
  color: #ffffff;
}

.prompt-textarea, .params-textarea {
  width: 100%;
  min-height: 120px;
  padding: 12px;
  border-radius: 8px;
  border: 1px solid #4b5563;
  background: rgba(255, 255, 255, 0.15);
  color: #1f2937;
  font-family: inherit;
  font-size: 1em;
  resize: vertical;
  transition: all 0.3s ease;
  box-sizing: border-box;
  outline: none;
  z-index: 10;
  position: relative;
}

.params-textarea {
  min-height: 80px;
  font-family: 'Courier New', monospace;
  font-size: 0.9em;
}

.prompt-textarea:focus, .params-textarea:focus {
  outline: none;
  border-color: #646cff;
  box-shadow: 0 0 0 3px rgba(100, 108, 255, 0.1);
  background: rgba(255, 255, 255, 0.2);
}

/* 增强placeholder样式 */
.prompt-textarea::placeholder,
.params-textarea::placeholder {
  color: #9ca3af;
  opacity: 1;
}

/* 确保输入框可以正常接收点击和焦点 */
.prompt-textarea,
.params-textarea {
  pointer-events: auto;
  cursor: text;
}

.action-buttons {
  display: flex;
  gap: 15px;
  margin-bottom: 15px;
}

.btn {
  padding: 12px 24px;
  border-radius: 8px;
  border: none;
  font-size: 1em;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.3s ease;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.btn-primary {
  background: #646cff;
  color: white;
}

.btn-primary:hover:not(:disabled) {
  background: #535bf2;
  transform: translateY(-1px);
}

.btn-secondary {
  background: #4b5563;
  color: #e5e7eb;
}

.btn-secondary:hover:not(:disabled) {
  background: #6b7280;
}

.btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
  transform: none;
}

.loading-spinner {
  width: 16px;
  height: 16px;
  border: 2px solid transparent;
  border-top: 2px solid currentColor;
  border-radius: 50%;
  animation: spin 1s linear infinite;
}

@keyframes spin {
  0% { transform: rotate(0deg); }
  100% { transform: rotate(360deg); }
}

.processing-status {
  display: flex;
  align-items: center;
  gap: 10px;
  color: #646cff;
  font-weight: 500;
  margin-bottom: 15px;
}

.step-indicator {
  width: 8px;
  height: 8px;
  background: #646cff;
  border-radius: 50%;
  animation: pulse 1.5s ease-in-out infinite;
}

@keyframes pulse {
  0% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.5; transform: scale(1.2); }
  100% { opacity: 1; transform: scale(1); }
}

.error-message {
  color: #ef4444;
  background: rgba(239, 68, 68, 0.1);
  border: 1px solid rgba(239, 68, 68, 0.2);
  border-radius: 8px;
  padding: 12px;
  margin-bottom: 20px;
  font-weight: 500;
}

.detection-results {
  background: rgba(16, 185, 129, 0.1);
  border: 1px solid rgba(16, 185, 129, 0.2);
  border-radius: 12px;
  padding: 20px;
  margin-bottom: 30px;
}

.detection-results h3 {
  color: #10b981;
  margin-top: 0;
  margin-bottom: 15px;
}

.entities-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.entity-item {
  display: flex;
  align-items: center;
  gap: 15px;
  padding: 10px;
  background: rgba(255, 255, 255, 0.05);
  border-radius: 8px;
  font-size: 0.9em;
}

.entity-type {
  background: #10b981;
  color: white;
  padding: 4px 8px;
  border-radius: 4px;
  font-weight: 600;
  text-transform: uppercase;
  font-size: 0.8em;
}

.entity-original {
  font-family: 'Courier New', monospace;
  color: #fbbf24;
  font-weight: 500;
  flex: 1;
}

.entity-position {
  color: #9ca3af;
  font-size: 0.8em;
}

.results-section {
  margin-top: 30px;
}

.results-section h3 {
  color: #646cff;
  margin-bottom: 20px;
}

.comparison-section {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  margin-bottom: 20px;
}

@media (max-width: 768px) {
  .comparison-section {
    grid-template-columns: 1fr;
  }
}

.comparison-panel {
  background: white;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid #e5e7eb;
  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06);
  transition: all 0.3s ease;
}

.comparison-panel:hover {
  box-shadow: 0 10px 15px -3px rgba(0, 0, 0, 0.1), 0 4px 6px -2px rgba(0, 0, 0, 0.05);
}

.comparison-panel.original {
  /* Removed left border */
}

.comparison-panel.desensitized {
  /* Removed left border */
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  background: #f9fafb;
  border-bottom: 1px solid #e5e7eb;
}

.panel-header h4 {
  margin: 0;
  font-size: 0.95em;
  font-weight: 600;
  color: #1f2937;
  display: flex;
  align-items: center;
  gap: 8px;
}

.copy-btn {
  background: #f3f4f6;
  border: 1px solid #e5e7eb;
  cursor: pointer;
  padding: 6px 8px;
  border-radius: 6px;
  transition: all 0.2s ease;
  font-size: 1em;
  color: #6b7280;
}

.copy-btn:hover {
  background: #e5e7eb;
  color: #374151;
  transform: translateY(-1px);
  box-shadow: 0 1px 3px 0 rgba(0, 0, 0, 0.1);
}

.content-display {
  margin: 0;
  padding: 16px;
  background: white;
  max-height: 200px;
  overflow-y: auto;
  font-family: 'Courier New', monospace;
  font-size: 0.9em;
  line-height: 1.5;
  color: #1f2937;
  white-space: pre-wrap;
  word-break: break-word;
  border-radius: 0 0 12px 12px;
}

.llm-response-panel {
  background: white;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid #e5e7eb;
  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06);
  transition: all 0.3s ease;
}

.llm-response-panel:hover {
  box-shadow: 0 10px 15px -3px rgba(0, 0, 0, 0.1), 0 4px 6px -2px rgba(0, 0, 0, 0.05);
}

.llm-response-content {
  padding: 16px;
  background: white;
  max-height: 400px;
  overflow-y: auto;
}

.llm-response-content pre {
  margin: 0;
  background: white;
  font-family: 'Courier New', monospace;
  font-size: 0.9em;
  line-height: 1.6;
  color: #1f2937;
  white-space: pre-wrap;
  word-break: break-word;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  padding: 12px;
}

.performance-info {
  background: #f9fafb;
  padding: 12px 16px;
  border-top: 1px solid #e5e7eb;
  text-align: right;
  color: #6b7280;
  font-size: 0.85em;
  border-radius: 0 0 12px 12px;
}

.features-section {
  margin-top: 40px;
}

.features-section h3 {
  text-align: center;
  color: #646cff;
  margin-bottom: 30px;
}

.feature-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(250px, 1fr));
  gap: 20px;
}

.feature-card {
  background: rgba(255, 255, 255, 0.05);
  border-radius: 12px;
  padding: 25px;
  text-align: center;
  border: 1px solid rgba(255, 255, 255, 0.1);
  transition: all 0.3s ease;
}

.feature-card:hover {
  transform: translateY(-5px);
  box-shadow: 0 10px 20px rgba(0, 0, 0, 0.1);
  border-color: rgba(100, 108, 255, 0.3);
}

.feature-icon {
  font-size: 2.5em;
  margin-bottom: 15px;
  color: #646cff;
}

.feature-card h4 {
  margin: 0 0 10px 0;
  color: #1a365d;
}

.feature-card p {
  margin: 0;
  color: #9ca3af;
  font-size: 0.9em;
  line-height: 1.5;
}

/* 响应式设计 */
@media (max-width: 640px) {
  .llm-desensitization {
    padding: 10px;
  }
  
  .title {
    font-size: 2em;
  }
  
  .input-section {
    padding: 15px;
  }
  
  .action-buttons {
    flex-direction: column;
  }
  
  .btn {
    width: 100%;
  }
}

/* 亮色模式支持 */
:global(.light) .llm-desensitization {
  color: #1f2937;
}

:global(.light) .input-section {
  background: #f9fafb;
  border-color: #e5e7eb;
}

:global(.light) .config-group label,
:global(.light) .form-group label {
  color: #374151;
}

:global(.light) .provider-select,
:global(.light) .strategy-select,
:global(.light) .prompt-textarea,
:global(.light) .params-textarea {
  background: white;
  color: #1e40af;
  border-color: #d1d5db;
}

:global(.light) .comparison-panel,
:global(.light) .llm-response-panel,
:global(.light) .feature-card {
  background: #f9fafb;
  border-color: #e5e7eb;
}

:global(.light) .content-display,
:global(.light) .llm-response-content pre {
  background: white;
  color: black;
}
.file-info {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 8px;
}
.file-name {
  color: #1f2937;
}
.file-type {
  color: #6b7280;
}
</style>