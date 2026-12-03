/**
 * Copies text to the clipboard. Uses the Clipboard API when the browser allows it and falls back to
 * a hidden text box + execCommand for older phone browsers and pages not served over HTTPS.
 * Resolves to true when the text was copied.
 */
export async function copyText(text) {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text)
      return true
    }
  } catch {
    // fall through to the older way
  }
  const box = document.createElement('textarea')
  box.value = text
  box.setAttribute('readonly', '')
  // Off screen, but 16px so iOS doesn't zoom while it's briefly focused.
  box.style.cssText = 'position:fixed;top:0;left:-9999px;opacity:0;font-size:16px'
  document.body.appendChild(box)
  box.select()
  box.setSelectionRange(0, text.length)
  let ok = false
  try {
    ok = document.execCommand('copy')
  } catch {
    ok = false
  }
  box.remove()
  return ok
}
