import {
    source, result, clearButton, copyButton, downloadButton,
    renderEditor, setText
} from "./editors.js"
import { enableExplorer, resetExplorer } from "./explorer.js"

const from = document.getElementById("from")
const to = document.getElementById("to")
const convertButton = document.getElementById("convert")
const fileInput = document.getElementById("file")
const examples = document.getElementById("examples")
const guide = document.getElementById("guide")
const themeButton = document.getElementById("theme")
const statusBar = document.getElementById("status")
const notice = document.getElementById("notice")
const maxBytes = 1_000_000
const themeKey = "formalink.theme"

let activeExample = "etudiant"
let sourceFormat = "xml"
let targetFormat = "json"
let revision = 0
let noticeTimer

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

function resetResult() {
    revision++
    resetExplorer()
    setText(result, "", targetFormat)
    source.removeAttribute("aria-invalid")
    source.removeAttribute("aria-describedby")
    notice.textContent = ""
    setStatus("ready", "Prêt")
}

function showError(message, invalidSource = false) {
    resetExplorer()
    if (invalidSource) {
        source.setAttribute("aria-invalid", "true")
        source.setAttribute("aria-describedby", "status")
    }
    setStatus("error", message)
    if (source.closest(".maximized")) {
        notify(message)
    } else {
        statusBar.scrollIntoView({ block: "nearest" })
    }
}

function revealStatus() {
    if (window.matchMedia("(max-width: 760px)").matches) {
        statusBar.scrollIntoView({ block: "nearest" })
    }
}

function setFormats(nextSource, nextTarget) {
    sourceFormat = nextSource
    targetFormat = nextTarget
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
    const canReuse = nextSource === targetFormat && result.value !== ""
    const text = canReuse ? result.value : source.value
    setFormats(nextSource, nextTarget)
    if (activeExample && !canReuse) {
        if (activeExample === "incorrect" && nextSource !== "xml") {
            loadExample("etudiant")
        } else {
            loadExample(activeExample)
        }
    } else {
        resetResult()
        setText(source, text, sourceFormat)
    }
}

function swapFormats() {
    changeDirection(targetFormat, sourceFormat)
}

async function requestConversion(input, output, content) {
    const body = JSON.stringify({ from: input, to: output, content })
    if (new Blob([body]).size > maxBytes) {
        throw new Error("La requête complète dépasse 1 Mo. Réduisez la taille du document.")
    }
    const response = await fetch("/api/convert", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body
    })
    const data = await response.json()
    if (!response.ok || data?.success !== true || typeof data.result !== "string") {
        const error = new Error(data?.message || "La conversion a échoué.")
        error.status = response.status
        throw error
    }
    return data.result
}

function showConversionError(error) {
    if (error.status === 400) {
        showError("Erreur de syntaxe — " + error.message, true)
    } else if (error instanceof TypeError) {
        showError("Serveur inaccessible. Vérifiez que FormaLink est démarré.")
    } else if (error instanceof SyntaxError) {
        showError("Le serveur a renvoyé une réponse illisible.")
    } else {
        showError(error.message)
    }
}

async function convertData() {
    resetResult()
    if (!source.value.trim()) {
        source.focus()
        showError("Saisissez un document à convertir.", true)
        return
    }
    const current = revision
    setStatus("busy", "Conversion en cours…")
    try {
        const output = await requestConversion(sourceFormat, targetFormat, source.value)
        if (current !== revision) return
        setText(result, output, targetFormat)
        setStatus("success", "Conversion réussie")
        if (sourceFormat === "json") {
            enableExplorer(source.value, notify)
        } else if (targetFormat === "json") {
            enableExplorer(result.value, notify)
        }
        revealStatus()
    } catch (error) {
        if (current === revision) showConversionError(error)
    }
}

async function loadExample(name) {
    if (name === "incorrect" && sourceFormat !== "xml") {
        setFormats("xml", sourceFormat)
    }
    activeExample = name
    resetResult()
    const current = revision
    setStatus("busy", "Chargement de l’exemple…")
    try {
        const response = await fetch("/examples/" + name + "." + sourceFormat)
        if (!response.ok) throw new Error()
        const text = await response.text()
        if (current !== revision) return
        setText(source, text.trimEnd(), sourceFormat)
        if (name === "incorrect") {
            setStatus("ready", "Document XML incorrect. Lancez la conversion pour repérer l’erreur.")
        } else {
            setStatus("ready", "Prêt")
        }
    } catch {
        if (current !== revision) return
        activeExample = ""
        showError("Impossible de charger cet exemple. Réessayez depuis le menu Exemples.")
    }
}

from.addEventListener("change", () => {
    const nextTarget = from.value === "xml" ? sourceFormat : "xml"
    changeDirection(from.value, nextTarget)
})

to.addEventListener("change", () => {
    const nextSource = to.value === "xml" ? targetFormat : "xml"
    changeDirection(nextSource, to.value)
})

document.getElementById("reverse").addEventListener("click", swapFormats)
convertButton.addEventListener("click", convertData)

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
    renderEditor(source, sourceFormat)
})

function clearInput() {
    activeExample = ""
    setText(source, "", sourceFormat)
    resetResult()
    source.focus()
}

function getFileFormat(name) {
    const extension = name.slice(name.lastIndexOf(".")).toLowerCase()
    if (extension === ".txt") return sourceFormat
    if (extension === ".xml") return "xml"
    if (extension === ".json") return "json"
    if (extension === ".yaml" || extension === ".yml") return "yaml"
    return ""
}

async function importFile() {
    const file = fileInput.files[0]
    if (!file) return
    fileInput.value = ""
    const current = ++revision
    const format = getFileFormat(file.name)
    if (!format) {
        showError("Choisissez un fichier .xml, .json, .yaml, .yml ou .txt.")
        return
    }
    if (file.size > maxBytes) {
        showError("Ce fichier dépasse la limite de 1 Mo.")
        return
    }
    let text
    try {
        const bytes = await file.arrayBuffer()
        text = new TextDecoder("utf-8", { fatal: true }).decode(bytes)
    } catch {
        if (current === revision) showError("Impossible de lire ce fichier en UTF-8.")
        return
    }
    if (current !== revision) return
    activeExample = ""
    if (format !== sourceFormat) {
        setFormats(format, format === "xml" ? "json" : "xml")
    }
    setText(source, text, format)
    resetResult()
    source.focus()
}

async function copyResult() {
    const current = revision
    try {
        await navigator.clipboard.writeText(result.value)
        if (current === revision) notify("Résultat copié")
    } catch {
        if (current !== revision) return
        result.focus()
        result.select()
        notify("Copie automatique indisponible. Utilisez Ctrl + C ou Cmd + C.")
    }
}

function downloadResult() {
    const file = new Blob([result.value], { type: "application/" + targetFormat + ";charset=utf-8" })
    const link = document.createElement("a")
    link.href = URL.createObjectURL(file)
    link.download = "resultat." + targetFormat
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}

clearButton.addEventListener("click", clearInput)
document.getElementById("import").addEventListener("click", () => fileInput.click())
fileInput.addEventListener("change", importFile)
copyButton.addEventListener("click", copyResult)
downloadButton.addEventListener("click", downloadResult)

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
        convertData()
    }
})

document.getElementById("guide-button").addEventListener("click", () => guide.showModal())
guide.querySelector("button").addEventListener("click", () => guide.close())

function applyTheme(theme) {
    const dark = theme === "dark"
    document.documentElement.dataset.theme = theme
    document.querySelector('meta[name="theme-color"]').content = dark ? "#111D22" : "#F8F7F2"
    themeButton.title = dark ? "Activer le thème clair" : "Activer le thème sombre"
    themeButton.setAttribute("aria-label", themeButton.title)
    setIcon(themeButton, dark ? "sun" : "moon")
}

function loadTheme() {
    try {
        const savedTheme = localStorage.getItem(themeKey)
        applyTheme(savedTheme === "dark" ? "dark" : "light")
    } catch {
        applyTheme("light")
    }
}

function toggleTheme() {
    const theme = document.documentElement.dataset.theme === "dark" ? "light" : "dark"
    applyTheme(theme)
    try {
        localStorage.setItem(themeKey, theme)
    } catch {
        notify("Le thème est appliqué, mais le navigateur ne peut pas le mémoriser.")
    }
}

themeButton.addEventListener("click", toggleTheme)

loadTheme()
setFormats(sourceFormat, targetFormat)
loadExample(activeExample)
