const source = document.getElementById("source")
const result = document.getElementById("result")
const from = document.getElementById("from")
const to = document.getElementById("to")
const convertButton = document.getElementById("convert")
const copyButton = document.getElementById("copy-result")
const downloadButton = document.getElementById("download-result")
const clearButton = document.getElementById("clear")
const fileInput = document.getElementById("file")
const examples = document.getElementById("examples")
const guide = document.getElementById("guide")
const themeButton = document.getElementById("theme")
const statusBar = document.getElementById("status")
const notice = document.getElementById("notice")

const samples = {
    student: `<etudiant id="001">
    <nom>Ahmed Bourqia</nom>
    <master>WISD</master>
    <semestre>1</semestre>
    <modules>
        <module>XML</module>
        <module>Java</module>
    </modules>
</etudiant>`,
    library: `<bibliotheque>
    <livre id="01">
        <titre>Le Petit Prince</titre>
        <auteur>Antoine de Saint-Exupéry</auteur>
    </livre>
    <livre id="02">
        <titre>Les Misérables</titre>
        <auteur>Victor Hugo</auteur>
    </livre>
</bibliotheque>`,
    price: '<prix devise="MAD">150</prix>'
}

let activeExample = "student"
let sourceFormat = "xml"
let targetFormat = "json"
let revision = 0
let noticeTimer
const drafts = new Map()

function setIcon(element, name) {
    element.querySelector("use").setAttribute("href", "#" + name)
}

function setStatus(state, message) {
    statusBar.dataset.state = state
    statusBar.querySelector("span").textContent = message
    setIcon(statusBar, state === "error" ? "error" : "check")
    convertButton.disabled = state === "busy"
    result.setAttribute("aria-busy", state === "busy")
}

function notify(message) {
    clearTimeout(noticeTimer)
    notice.textContent = message
    noticeTimer = setTimeout(() => notice.textContent = "", 3000)
}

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

function render(area, format) {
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
    const preview = editor.querySelector("pre")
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
    syncScroll(area)
    if (area === source) {
        clearButton.disabled = !text
        updatePosition()
    } else {
        copyButton.disabled = !text
        downloadButton.disabled = !text
    }
}

function setText(area, text, format) {
    area.value = text
    area.setSelectionRange(0, 0)
    area.scrollTop = 0
    area.scrollLeft = 0
    render(area, format)
}

function resetResult() {
    revision++
    setText(result, "", targetFormat)
    source.removeAttribute("aria-invalid")
    setStatus("ready", "Prêt")
}

function revealStatus() {
    if (window.matchMedia("(max-width: 760px)").matches) {
        statusBar.scrollIntoView({ block: "nearest" })
    }
}

function updateFormats() {
    from.value = sourceFormat
    to.value = targetFormat
    for (const selector of [from, to]) {
        selector.parentElement.dataset.format = selector.value
        setIcon(selector.parentElement, selector.value)
    }
    for (const area of [source, result]) {
        const tag = area.closest(".editor").querySelector(".tag")
        const format = area === source ? sourceFormat : targetFormat
        tag.dataset.format = format
        tag.textContent = format.toUpperCase()
    }
    source.placeholder = "Saisissez ou collez votre " + sourceFormat.toUpperCase() + " ici…"
}

function changeDirection(nextSource, nextTarget) {
    const previousSource = sourceFormat
    if (!activeExample) drafts.set(sourceFormat, source.value)
    const reusableResult = nextSource === targetFormat ? result.value : ""
    sourceFormat = nextSource
    targetFormat = nextTarget
    updateFormats()
    resetResult()
    if (activeExample) {
        loadExample(activeExample)
    } else if (previousSource !== nextSource) {
        setText(source, reusableResult || drafts.get(nextSource) || "", nextSource)
    }
}

async function requestConversion(input, output, content) {
    const response = await fetch("/api/convert", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ from: input, to: output, content })
    })
    const data = await response.json()
    if (!response.ok || !data.success || typeof data.result !== "string") {
        const error = new Error(data.message || "La conversion a échoué.")
        error.status = response.status
        throw error
    }
    return data.result
}

async function convert(sampleXml = "") {
    resetResult()
    if (!sampleXml && !source.value.trim()) {
        setStatus("error", "Saisissez un document à convertir.")
        source.focus()
        revealStatus()
        return
    }
    const current = revision
    setStatus("busy", "Conversion en cours…")
    try {
        if (sampleXml && sourceFormat !== "xml") {
            const sample = await requestConversion("xml", sourceFormat, sampleXml)
            if (current !== revision) return
            setText(source, sample, sourceFormat)
        }
        const output = await requestConversion(sourceFormat, targetFormat, source.value)
        if (current !== revision) return
        setText(result, output, targetFormat)
        setStatus("success", "Conversion réussie")
    } catch (error) {
        if (current !== revision) return
        if (error.status === 400) {
            source.setAttribute("aria-invalid", "true")
            setStatus("error", "Erreur de syntaxe — " + error.message)
        } else if (error.status) {
            setStatus("error", error.message)
        } else {
            setStatus("error", "Serveur inaccessible. Vérifiez que FormaLink est démarré.")
        }
    }
    if (!sampleXml) revealStatus()
}

function loadExample(name) {
    activeExample = name
    setText(source, sourceFormat === "xml" ? samples[name] : "", sourceFormat)
    convert(samples[name])
}

from.addEventListener("change", () => {
    const nextTarget = from.value === "xml" ? sourceFormat : "xml"
    changeDirection(from.value, nextTarget)
})

to.addEventListener("change", () => {
    const nextSource = to.value === "xml" ? targetFormat : "xml"
    changeDirection(nextSource, to.value)
})

document.getElementById("reverse").addEventListener("click", () => {
    changeDirection(targetFormat, sourceFormat)
})

convertButton.addEventListener("click", () => convert())

for (const button of examples.querySelectorAll("button")) {
    button.addEventListener("click", () => {
        examples.open = false
        examples.querySelector("summary").focus()
        loadExample(button.dataset.example)
    })
}

document.addEventListener("click", event => {
    if (!examples.contains(event.target)) examples.open = false
})

source.addEventListener("input", () => {
    activeExample = ""
    resetResult()
    render(source, sourceFormat)
})

source.addEventListener("selectionchange", updatePosition)
for (const area of [source, result]) {
    area.addEventListener("scroll", () => syncScroll(area))
    new ResizeObserver(() => syncScroll(area)).observe(area)
}

clearButton.addEventListener("click", () => {
    activeExample = ""
    drafts.clear()
    setText(source, "", sourceFormat)
    resetResult()
    source.focus()
})

document.getElementById("import").addEventListener("click", () => fileInput.click())

fileInput.addEventListener("change", async () => {
    const file = fileInput.files[0]
    if (!file) return
    fileInput.value = ""
    const extension = file.name.split(".").pop().toLowerCase()
    const format = extension === "yml" ? "yaml" : extension
    if (!["xml", "json", "yaml"].includes(format)) {
        notify("Choisissez un fichier XML, JSON ou YAML.")
        return
    }
    if (file.size > 1_000_000) {
        notify("Ce fichier dépasse la limite de 1 Mo.")
        return
    }
    const current = ++revision
    try {
        const bytes = await file.arrayBuffer()
        const text = new TextDecoder("utf-8", { fatal: true }).decode(bytes)
        if (current !== revision) return
        activeExample = ""
        drafts.clear()
        sourceFormat = format
        targetFormat = format === "xml" ? (targetFormat === "yaml" ? "yaml" : "json") : "xml"
        updateFormats()
        setText(source, text, format)
        resetResult()
        source.focus()
    } catch {
        if (current === revision) {
            resetResult()
            setStatus("error", "Impossible de lire ce fichier en UTF-8.")
        }
    }
})

copyButton.addEventListener("click", async () => {
    try {
        await navigator.clipboard.writeText(result.value)
        notify("Résultat copié")
    } catch {
        result.focus()
        result.select()
        notify("Utilisez Ctrl + C pour copier la sélection.")
    }
})

downloadButton.addEventListener("click", () => {
    const file = new Blob([result.value], { type: "application/" + targetFormat + ";charset=utf-8" })
    const link = document.createElement("a")
    link.href = URL.createObjectURL(file)
    link.download = "formalink." + targetFormat
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
})

function toggleEditor(button) {
    const editor = button.closest(".editor")
    const expanded = editor.classList.toggle("maximized")
    const name = editor.contains(source) ? "la source" : "le résultat"
    button.title = expanded ? "Réduire " + name : "Agrandir " + name
    button.setAttribute("aria-label", button.title)
    setIcon(button, expanded ? "close" : "expand")
    for (const section of document.querySelectorAll("header, .toolbar, .editor, .explore")) {
        if (section !== editor) section.inert = expanded
    }
    button.focus()
}

for (const button of document.querySelectorAll(".expand")) {
    button.addEventListener("click", () => toggleEditor(button))
}

document.addEventListener("keydown", event => {
    if (guide.open) return
    const expanded = document.querySelector(".maximized .expand")
    if (event.key === "Escape") {
        if (examples.open) {
            examples.open = false
            examples.querySelector("summary").focus()
        } else if (expanded) {
            toggleEditor(expanded)
        }
    }
    if ((event.ctrlKey || event.metaKey) && event.key === "Enter" && !convertButton.disabled) {
        event.preventDefault()
        if (expanded) toggleEditor(expanded)
        convert()
    }
})

document.getElementById("guide-button").addEventListener("click", () => guide.showModal())
guide.querySelector("button").addEventListener("click", () => guide.close())

themeButton.addEventListener("click", () => {
    const dark = document.documentElement.dataset.theme !== "dark"
    document.documentElement.dataset.theme = dark ? "dark" : "light"
    themeButton.title = dark ? "Activer le thème clair" : "Activer le thème sombre"
    themeButton.setAttribute("aria-label", themeButton.title)
    setIcon(themeButton, dark ? "sun" : "moon")
})

updateFormats()
loadExample(activeExample)
