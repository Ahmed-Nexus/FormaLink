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
const explorer = document.getElementById("explorer")
const tree = document.getElementById("data-tree")
const rows = document.getElementById("mapping-rows")
const explanation = document.getElementById("explanation")
const explorerTabs = explorer.querySelectorAll('[role="tab"]')
const maxNodes = 200
const maxLevels = 16
const maxMappings = 30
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

function render(area, format) {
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

function setText(area, text, format) {
    area.value = text
    area.setSelectionRange(0, 0)
    area.scrollTop = 0
    area.scrollLeft = 0
    render(area, format)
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
        explorer.hidden = sourceFormat !== "json" && targetFormat !== "json"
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
    render(source, sourceFormat)
})

source.addEventListener("selectionchange", updatePosition)
for (const area of [source, result]) {
    area.addEventListener("scroll", () => syncScroll(area))
    new ResizeObserver(() => syncScroll(area)).observe(area)
}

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

function selectTab(selected) {
    for (const tab of explorerTabs) {
        const active = tab === selected
        tab.setAttribute("aria-selected", active)
        tab.tabIndex = active ? 0 : -1
        document.getElementById(tab.getAttribute("aria-controls")).hidden = !active
    }
    if (explorer.open) explorer.scrollIntoView({ block: "start" })
}

function resetExplorer() {
    if (explorer.hidden) return
    explorer.hidden = true
    explorer.open = false
    tree.replaceChildren()
    rows.replaceChildren()
    explanation.textContent = ""
    document.getElementById("tree-limit").textContent = ""
    document.getElementById("mapping-limit").textContent = ""
    selectTab(explorerTabs[0])
}

function makeElement(tag, style, text) {
    const element = document.createElement(tag)
    element.className = style
    element.textContent = text
    return element
}

function childPaths(parent, key) {
    if (typeof key === "number") {
        return {
            xml: parent.xml + "[" + (key + 1) + "]",
            json: parent.json + "[" + key + "]",
            index: key
        }
    }
    const step = key === "#text" ? "text()" : key
    return {
        xml: parent.xml + "/" + step,
        json: parent.json + "[" + JSON.stringify(key) + "]",
        index: parent.index
    }
}

function createBranch(parent, name, value, depth) {
    const array = Array.isArray(value)
    const branch = document.createElement("details")
    branch.open = depth < 4
    const heading = document.createElement("summary")
    const label = array ? "Tableau (" + value.length + ")" : "Objet { }"
    heading.append(makeElement("span", "property", name))
    heading.append(makeElement("span", array ? "array-type" : "object-type", label))
    const children = document.createElement("div")
    children.className = "children"
    branch.append(heading, children)
    parent.append(branch)
    return children
}

function createLeaf(parent, name, text) {
    const line = document.createElement("div")
    line.className = "leaf"
    line.append(makeElement("span", "property", name))
    if (name.startsWith("@")) {
        line.append(makeElement("span", "attribute-type", "Attribut"))
    } else if (name === "#text") {
        line.append(makeElement("span", "attribute-type", "Texte"))
    }
    line.append(makeElement("span", "leaf-value", text))
    parent.append(line)
}

function explainValue(name, value, paths, depth) {
    const notes = []
    if (name.startsWith("@")) {
        notes.push("Le préfixe @ de la clé JSON indique un attribut XML.")
    } else if (name === "#text") {
        notes.push("#text conserve le texte d’un élément XML qui porte aussi des attributs.")
    } else if (paths.index === null && depth > 1) {
        notes.push("Un élément XML contenant plusieurs enfants devient généralement un objet JSON. La clé correspond ici à un enfant.")
    }
    if (paths.index !== null) {
        if (notes.length === 0) notes.push("Les éléments XML répétés forment un tableau JSON.")
        notes.push("XPath compte à partir de 1 et JSON de 0. La position " + (paths.index + 1) + " donne l’indice " + paths.index + ".")
    }
    if (value === "") notes.push("Les deux guillemets indiquent une chaîne vide.")
    if (value === null) notes.push("La valeur JSON null donne un contenu XML vide.")
    if (notes.length === 0) notes.push("Le nom de l’élément XML devient une clé JSON. Sa valeur correspond au texte de l’élément.")
    return notes.join(" ")
}

function selectRow(button, message) {
    const previous = rows.querySelector('[aria-pressed="true"]')
    if (previous) previous.setAttribute("aria-pressed", "false")
    button.setAttribute("aria-pressed", "true")
    explanation.textContent = message
}

function addMapping(paths, text, message) {
    const row = rows.insertRow()
    const button = makeElement("button", "xml-path", paths.xml)
    button.setAttribute("aria-pressed", "false")
    row.insertCell().append(button)
    row.insertCell().textContent = paths.json
    row.insertCell().textContent = text
    row.addEventListener("click", () => selectRow(button, message))
    if (rows.rows.length === 1) selectRow(button, message)
}

function visitNode(name, value, paths, parent, depth, progress) {
    const visible = depth < maxLevels && progress.nodes < maxNodes
    if (visible) {
        progress.nodes++
    } else {
        progress.limited = true
    }

    if (value === null || typeof value !== "object") {
        const text = value === "" ? '""' : String(value)
        if (visible) createLeaf(parent, name, text)
        progress.values++
        if (progress.values <= maxMappings) {
            addMapping(paths, text, explainValue(name, value, paths, depth))
        }
        return
    }

    let children
    if (visible) children = createBranch(parent, name, value, depth)
    const array = Array.isArray(value)
    for (const key of Object.keys(value)) {
        if (progress.values > maxMappings && (!visible || progress.nodes >= maxNodes)) {
            progress.limited = true
            break
        }
        const next = childPaths(paths, array ? Number(key) : key)
        const label = array ? "[" + key + "]" : key
        visitNode(label, value[key], next, children, depth + 1, progress)
    }
}

function keepNumberText(key, value, context) {
    if (typeof value === "number" && context?.source) return context.source
    return value
}

function buildExplorer() {
    const data = sourceFormat === "json" ? JSON.parse(source.value, keepNumberText) : JSON.parse(result.value)
    const progress = { nodes: 0, values: 0, limited: false }
    const root = { xml: "", json: "$", index: null }
    visitNode("$", data, root, tree, 0, progress)
    if (progress.limited) {
        document.getElementById("tree-limit").textContent =
            "Arbre partiel. L’affichage est limité à " + maxNodes + " nœuds et " + maxLevels + " niveaux."
    }
    if (progress.values > maxMappings) {
        document.getElementById("mapping-limit").textContent =
            "Seules les " + maxMappings + " premières valeurs sont affichées."
    } else if (progress.values === 0) {
        explanation.textContent = "Cet objet ne contient aucune valeur simple à comparer."
    }
}

function toggleBranches(open) {
    for (const branch of tree.querySelectorAll("details")) {
        branch.open = open
    }
    if (open) explorer.scrollIntoView({ block: "start" })
}

explorer.addEventListener("toggle", () => {
    if (!explorer.open || explorer.hidden) return
    if (!tree.firstChild) {
        try {
            buildExplorer()
        } catch {
            resetExplorer()
            notify("L’exploration est indisponible pour ce document. Le résultat reste accessible.")
            return
        }
    }
    explorer.scrollIntoView({ block: "start" })
})

for (const tab of explorerTabs) {
    tab.addEventListener("click", () => selectTab(tab))
    tab.addEventListener("keydown", event => {
        if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return
        event.preventDefault()
        let next = tab === explorerTabs[0] ? explorerTabs[1] : explorerTabs[0]
        if (event.key === "Home") next = explorerTabs[0]
        if (event.key === "End") next = explorerTabs[1]
        selectTab(next)
        next.focus()
    })
}

document.getElementById("expand-all").addEventListener("click", () => toggleBranches(true))
document.getElementById("collapse-all").addEventListener("click", () => toggleBranches(false))

loadTheme()
setFormats(sourceFormat, targetFormat)
loadExample(activeExample)
