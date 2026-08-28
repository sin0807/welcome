import http from './http'

export const registerApi = (username, password) =>
  http.post('/auth/register', { username, password })

export const loginApi = (username, password) =>
  http.post('/auth/login', { username, password })
