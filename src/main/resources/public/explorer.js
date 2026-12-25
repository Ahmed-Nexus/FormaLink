const explorer = document.getElementById("explorer")
const tree = document.getElementById("data-tree")
const rows = document.getElementById("mapping-rows")
const explanation = document.getElementById("explanation")
const explorerTabs = explorer.querySelectorAll('[role="tab"]')
const maxNodes = 200
const maxLevels = 16
const maxMappings = 30

function selectTab(selected) {
    for (const tab of explorerTabs) {
        const active = tab === selected
        tab.setAttribute("aria-selected", active)
        tab.tabIndex = active ? 0 : -1
        document.getElementById(tab.getAttribute("aria-controls")).hidden = !active
    }
    if (explorer.open) explorer.scrollIntoView({ block: "start" })
}

export function resetExplorer() {
    if (explorer.hidden) return
    explorer.ontoggle = null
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

function buildExplorer(json) {
    const data = JSON.parse(json, keepNumberText)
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

export function enableExplorer(json, notify) {
    explorer.hidden = false
    explorer.ontoggle = function () {
        if (!explorer.open) return
        try {
            if (!tree.firstChild) buildExplorer(json)
            explorer.scrollIntoView({ block: "start" })
        } catch {
            resetExplorer()
            notify("L’exploration est indisponible pour ce document. Le résultat reste accessible.")
        }
    }
}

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
