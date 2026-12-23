import { connect } from './client.js'
// @native-module

export const openTattempo = () =>
  connect(
    (input) =>
      new Promise((resolve, reject) => {
        if (!native || typeof native.request !== 'function') {
          reject(new Error('Missing Tattempo bridge'))
          return
        }
        native.request(input, resolve)
      })
  )
