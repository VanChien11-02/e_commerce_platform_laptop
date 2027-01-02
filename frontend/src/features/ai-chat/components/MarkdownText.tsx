import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

interface MarkdownTextProps {
  content: string
  inverse?: boolean
}

function renderInline(text: string, inverse: boolean, keyPrefix: string): ReactNode[] {
  const nodes: ReactNode[] = []
  const tokenRegex = /(\*\*[^*]+\*\*|`[^`]+`|\[([^\]]+)\]\(([^)]+)\)|\*[^*\n]+\*)/g
  let lastIndex = 0
  let match: RegExpExecArray | null
  let idx = 0

  while ((match = tokenRegex.exec(text)) !== null) {
    if (match.index > lastIndex) {
      nodes.push(text.slice(lastIndex, match.index))
    }
    const token = match[0]
    const key = `${keyPrefix}-${idx++}`

    if (token.startsWith('**') && token.endsWith('**')) {
      nodes.push(
        <strong key={key} className={inverse ? 'font-bold text-white' : 'font-bold text-slate-900'}>
          {token.slice(2, -2)}
        </strong>,
      )
    } else if (token.startsWith('`') && token.endsWith('`')) {
      nodes.push(
        <code
          key={key}
          className={`font-code rounded px-1 py-0.5 text-[11px] ${
            inverse ? 'bg-white/20 text-white' : 'bg-slate-100 text-blue-700'
          }`}
        >
          {token.slice(1, -1)}
        </code>,
      )
    } else if (token.startsWith('[')) {
      const label = match[2]
      const href = match[3].trim()
      if (href.startsWith('/')) {
        nodes.push(
          <Link
            key={key}
            to={href}
            className={`font-semibold underline decoration-1 underline-offset-2 ${
              inverse ? 'text-sky-100 hover:text-white' : 'text-blue-600 hover:text-blue-800'
            }`}
          >
            {label}
          </Link>,
        )
      } else if (href.startsWith('https://')) {
        nodes.push(
          <a
            key={key}
            href={href}
            target="_blank"
            rel="noopener noreferrer"
            className={`font-semibold underline decoration-1 underline-offset-2 ${
              inverse ? 'text-sky-100 hover:text-white' : 'text-blue-600 hover:text-blue-800'
            }`}
          >
            {label}
          </a>,
        )
      } else {
        nodes.push(label)
      }
    } else if (token.startsWith('*') && token.endsWith('*')) {
      nodes.push(
        <em key={key} className="italic">
          {token.slice(1, -1)}
        </em>,
      )
    }
    lastIndex = match.index + token.length
  }

  if (lastIndex < text.length) {
    nodes.push(text.slice(lastIndex))
  }
  return nodes
}

function isTableSeparator(line: string): boolean {
  return /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$/.test(line)
}

function splitTableRow(line: string): string[] {
  return line
    .trim()
    .replace(/^\|/, '')
    .replace(/\|$/, '')
    .split('|')
    .map(cell => cell.trim())
}

/**
 * Lightweight, XSS-safe Markdown renderer supporting headings, lists, blockquotes,
 * basic tables, inline bold/italic/code, and internal/https links.
 */
export function MarkdownText({ content, inverse = false }: MarkdownTextProps) {
  const lines = content.replace(/\r\n/g, '\n').split('\n')
  const blocks: ReactNode[] = []

  let i = 0
  let blockIdx = 0

  while (i < lines.length) {
    const line = lines[i]
    const trimmed = line.trim()

    if (!trimmed) {
      i++
      continue
    }

    // Markdown table
    if (trimmed.includes('|') && i + 1 < lines.length && isTableSeparator(lines[i + 1])) {
      const headers = splitTableRow(lines[i])
      i += 2
      const rows: string[][] = []
      while (i < lines.length && lines[i].trim().includes('|')) {
        rows.push(splitTableRow(lines[i]))
        i++
      }
      blocks.push(
        <div key={`tbl-${blockIdx++}`} className="my-2 overflow-x-auto rounded-lg border border-slate-200 bg-white">
          <table className="w-full border-collapse text-left text-[11px] text-slate-700">
            <thead>
              <tr className="border-b border-slate-200 bg-slate-50">
                {headers.map((h, idx) => (
                  <th key={idx} className="px-2.5 py-1.5 font-bold text-slate-900">
                    {renderInline(h, false, `th-${blockIdx}-${idx}`)}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {rows.map((row, rIdx) => (
                <tr key={rIdx}>
                  {row.map((cell, cIdx) => (
                    <td key={cIdx} className="px-2.5 py-1.5">
                      {renderInline(cell, false, `td-${blockIdx}-${rIdx}-${cIdx}`)}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>,
      )
      continue
    }

    // Heading (### or ##)
    const headingMatch = trimmed.match(/^#{1,4}\s+(.+)$/)
    if (headingMatch) {
      blocks.push(
        <h4
          key={`h-${blockIdx++}`}
          className={`mt-2 mb-1 text-xs font-extrabold ${inverse ? 'text-white' : 'text-slate-900'}`}
        >
          {renderInline(headingMatch[1], inverse, `hd-${blockIdx}`)}
        </h4>,
      )
      i++
      continue
    }

    // Blockquote
    if (trimmed.startsWith('> ')) {
      const quoteLines: string[] = []
      while (i < lines.length && lines[i].trim().startsWith('> ')) {
        quoteLines.push(lines[i].trim().slice(2))
        i++
      }
      blocks.push(
        <blockquote
          key={`q-${blockIdx++}`}
          className={`my-1.5 border-l-2 pl-2.5 text-xs ${
            inverse ? 'border-sky-200/70 text-sky-50' : 'border-blue-500 bg-blue-50/70 py-1.5 pr-2 rounded-r-lg text-slate-700'
          }`}
        >
          {renderInline(quoteLines.join(' '), inverse, `qt-${blockIdx}`)}
        </blockquote>,
      )
      continue
    }

    // Unordered list
    if (/^[-*•]\s+/.test(trimmed)) {
      const items: string[] = []
      while (i < lines.length && /^[-*•]\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^[-*•]\s+/, ''))
        i++
      }
      blocks.push(
        <ul key={`ul-${blockIdx++}`} className="my-1.5 list-disc space-y-1 pl-4">
          {items.map((item, idx) => (
            <li key={idx}>{renderInline(item, inverse, `li-${blockIdx}-${idx}`)}</li>
          ))}
        </ul>,
      )
      continue
    }

    // Ordered list
    if (/^\d+\.\s+/.test(trimmed)) {
      const items: string[] = []
      while (i < lines.length && /^\d+\.\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^\d+\.\s+/, ''))
        i++
      }
      blocks.push(
        <ol key={`ol-${blockIdx++}`} className="my-1.5 list-decimal space-y-1 pl-4">
          {items.map((item, idx) => (
            <li key={idx}>{renderInline(item, inverse, `oli-${blockIdx}-${idx}`)}</li>
          ))}
        </ol>,
      )
      continue
    }

    // Regular paragraph
    const paraLines: string[] = [trimmed]
    i++
    while (
      i < lines.length &&
      lines[i].trim() !== '' &&
      !/^(#{1,4}\s+|[-*•]\s+|\d+\.\s+|>\s+)/.test(lines[i].trim()) &&
      !(lines[i].includes('|') && i + 1 < lines.length && isTableSeparator(lines[i + 1]))
    ) {
      paraLines.push(lines[i].trim())
      i++
    }
    blocks.push(
      <p key={`p-${blockIdx++}`} className="my-1 leading-relaxed first:mt-0 last:mb-0">
        {paraLines.map((pl, idx) => (
          <span key={idx}>
            {idx > 0 && <br />}
            {renderInline(pl, inverse, `pl-${blockIdx}-${idx}`)}
          </span>
        ))}
      </p>,
    )
  }

  return <div className="space-y-1 text-[13px] break-words">{blocks}</div>
}
