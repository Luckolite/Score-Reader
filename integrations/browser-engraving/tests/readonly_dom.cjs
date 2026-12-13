// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
// Test-only XML DOM facade for the source controls.

const xml = require(process.env.MUSIC_SHEETS_XML_JS || 'xml-js');

class Element {
    constructor(node) {
        this.localName = node.name.split(':').pop();
        this.tagName = node.name;
        this.attributeValues = node.attributes || {};
        this.attributes = Object.entries(this.attributeValues)
            .map(([name, value]) => ({ name, value }));
        this.parts = node.elements || [];
        this.children = this.parts
            .filter(part => part.type === 'element')
            .map(part => new Element(part));
    }

    getAttribute(name) {
        return Object.hasOwn(this.attributeValues, name) ? this.attributeValues[name] : null;
    }

    get textContent() {
        return this.parts.map(part => {
            if (part.type === 'text') return part.text;
            if (part.type === 'cdata') return part.cdata;
            if (part.type === 'element') return new Element(part).textContent;
            return '';
        }).join('');
    }

    getElementsByTagName(tag) {
        return this.children.flatMap(child => matchingElements(child, tag));
    }

    querySelectorAll(selector) {
        const parts = selector.split('>').map(part => part.trim());
        if (parts.length !== 2) throw Error('Unsupported audit selector ' + selector);
        return this.getElementsByTagName(parts[0])
            .flatMap(node => node.children.filter(child => child.localName === parts[1]));
    }
}

function matchingElements(node, tag) {
    return [
        ...(node.tagName === tag || tag === '*' ? [node] : []),
        ...node.getElementsByTagName(tag),
    ];
}

function parse(text) {
    const document = xml.xml2js(text, { compact: false });
    const roots = document.elements.filter(node => node.type === 'element');
    if (roots.length !== 1) throw Error('One root required');
    const root = new Element(roots[0]);
    return {
        documentElement: root,
        getElementsByTagName: tag => matchingElements(root, tag),
        querySelectorAll: selector => root.querySelectorAll(selector),
    };
}

module.exports = { parse };
