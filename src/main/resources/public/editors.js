export const source = document.getElementById("source")
export const result = document.getElementById("result")
export const copyButton = document.getElementById("copy-result")
export const downloadButton = document.getElementById("download-result")
export const clearButton = document.getElementById("clear")

function characterCount(text) {
    let count = 0
    for (const character of text) {
        count++
    }
    return count
}

function updatePosition() {
    const before = source.value.slice(0, source.selectionStart)
    const line = before.split("\n").length
    const column = characterCount(before.slice(before.lastIndexOf("\n") + 1)) + 1
    document.getElementById("position").textContent = "Lig. " + line + ", col. " + column
}

function syncScroll(area) {
    const box = area.parentElement
    const preview = box.querySelector("pre")
    preview.style.width = area.clientWidth + "px"
    preview.style.height = area.clientHeight + "px"
    preview.scrollLeft = area.scrollLeft
    preview.scrollTop = area.scrollTop

    const gutter = box.querySelector(".gutter")
    const height = parseFloat(getComputedStyle(area).lineHeight)
    const first = Math.floor(area.scrollTop / height) + 1
    const last = Math.min(Number(gutter.dataset.lines), first + Math.ceil(area.clientHeight / height))
    const numbers = []
    for (let line = first; line <= last; line++) {
        numbers.push(line)
    }
    gutter.textContent = numbers.join("\n") + "\n\n"
    gutter.scrollTop = area.scrollTop % height
}

function addColor(preview, text, style) {
    const span = document.createElement("span")
    span.className = style
    span.textContent = text
    preview.append(span)
}

function colorXml(preview, text) {
    let style = ""
    let quote = ""
    let start = 0
    for (let i = 0; i < text.length; i++) {
        const character = text[i]
        if (quote) {
            if (character === quote) {
                addColor(preview, text.slice(start, i + 1), "string")
                quote = ""
                start = i + 1
            }
        } else if (character === "<") {
            preview.append(text.slice(start, i))
            style = "key"
            start = i
        } else if (style && character === ">") {
            addColor(preview, text.slice(start, i), style)
            addColor(preview, ">", "key")
            style = ""
            start = i + 1
        } else if (style === "key" && character.trim() === "") {
            addColor(preview, text.slice(start, i), style)
            style = "attribute"
            start = i
        } else if (style && (character === '"' || character === "'")) {
            addColor(preview, text.slice(start, i), style)
            quote = character
            start = i
        }
    }
    preview.append(text.slice(start))
}

function colorData(preview, text, format) {
    const pattern = format === "json"
        ? /"(?:\\.|[^"\\])*"|\b(?:true|false|null)\b|-?\d+(?:\.\d+)?/g
        : /"(?:\\.|[^"\\])*"|'[^'\n]*'|[^\s:[\]{},]+/g
    let index = 0
    for (const match of text.matchAll(pattern)) {
        preview.append(text.slice(index, match.index))
        index = match.index + match[0].length
        const isKey = text[index] === ":"
        addColor(preview, match[0], isKey ? "key" : "string")
    }
    preview.append(text.slice(index))
}

function updateStatistics(area) {
    const editor = area.closest(".editor")
    const text = area.value
    const lines = text ? text.split("\n").length : 0
    const count = characterCount(text)
    const lineLabel = lines > 1 ? " lignes" : " ligne"
    const charLabel = count > 1 ? " caractères" : " caractère"
    editor.querySelector(".stats").textContent = lines.toLocaleString("fr") + lineLabel
        + "  ·  " + count.toLocaleString("fr") + charLabel
    const gutter = editor.querySelector(".gutter")
    gutter.dataset.lines = Math.max(1, lines)
    gutter.style.setProperty("--digits", String(lines).length)
    if (area === source) updatePosition()
}

function updateHighlight(area, format) {
    const text = area.value
    const preview = area.parentElement.querySelector("pre")
    preview.replaceChildren()
    const highlight = text.length > 0 && text.length <= 30000
    area.classList.toggle("highlighted", highlight)
    if (highlight) {
        if (format === "xml") {
            colorXml(preview, text)
        } else {
            colorData(preview, text, format)
        }
        if (text.endsWith("\n")) preview.append("\n")
    }
}

export function renderEditor(area, format) {
    updateStatistics(area)
    updateHighlight(area, format)
    syncScroll(area)
    if (area === source) {
        clearButton.disabled = !area.value
    } else {
        copyButton.disabled = !area.value
        downloadButton.disabled = !area.value
    }
}

export function setText(area, text, format) {
    area.value = text
    area.setSelectionRange(0, 0)
    area.scrollTop = 0
    area.scrollLeft = 0
    renderEditor(area, format)
}

source.addEventListener("selectionchange", updatePosition)
for (const area of [source, result]) {
    area.addEventListener("scroll", () => syncScroll(area))
    new ResizeObserver(() => syncScroll(area)).observe(area)
}
