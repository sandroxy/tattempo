import NativeTattempo from './src/NativeTattempo'
import { connect } from './shared/client'
export const openTattempo = () => connect((input) => NativeTattempo.request(input))
