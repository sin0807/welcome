import http from './http'

export const fetchResourceA = () => http.get('/resource-a')

// 资源 B：权限由后端强制校验，前端只是发起请求并展示结果（403 由后端返回）
export const fetchResourceB = () => http.get('/resource-b')
