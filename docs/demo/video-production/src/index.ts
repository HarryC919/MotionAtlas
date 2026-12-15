import {cancelRender, continueRender, delayRender, registerRoot} from 'remotion'
import {RemotionRoot} from './Root'

const ready = delayRender('Load local STIX Two Text')
new FontFace('STIX Two Text', 'local("STIX Two Text"), local("STIXTwoText"), local("STIXTwoText-Regular")')
  .load()
  .then(face => {
    document.fonts.add(face)
    continueRender(ready)
  })
  .catch(cancelRender)

registerRoot(RemotionRoot)
