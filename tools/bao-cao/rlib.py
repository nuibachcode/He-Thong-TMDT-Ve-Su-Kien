"""Helpers that insert content into the team's report using its own styles.

Every element is built as raw WordprocessingML so it matches what is already
in the document: Heading 1/2 with numbering numId 10, ReportLabel + SEQ Bang
for table titles, Caption + SEQ Hinh for figures, ReportTable cells.
"""
import copy
import os
from docx.oxml import parse_xml
from docx.oxml.ns import nsdecls, qn
from docx.shared import Cm
from xml.sax.saxutils import escape

W = nsdecls("w")
TABLE_W = 9071  # dxa, same as the existing tables (1814 + 7257)


def _runs(text, bold=False, size=None):
    """text may contain **bold** segments."""
    out = []
    parts = text.split("**")
    for i, part in enumerate(parts):
        if not part:
            continue
        b = bold or (i % 2 == 1)
        rpr = ""
        if b or size:
            rpr = "<w:rPr>" + ("<w:b/>" if b else "") + (f'<w:sz w:val="{size}"/><w:szCs w:val="{size}"/>' if size else "") + "</w:rPr>"
        out.append(f'<w:r>{rpr}<w:t xml:space="preserve">{escape(part)}</w:t></w:r>')
    return "".join(out)


def _seq(name, size=None):
    rpr = f'<w:rPr><w:sz w:val="{size}"/><w:szCs w:val="{size}"/></w:rPr>' if size else ""
    szx = f'<w:sz w:val="{size}"/><w:szCs w:val="{size}"/>' if size else ""
    rpr_np = f'<w:rPr><w:noProof/>{szx}</w:rPr>'
    return (f'<w:r>{rpr}<w:fldChar w:fldCharType="begin"/></w:r>'
            f'<w:r>{rpr}<w:instrText xml:space="preserve"> SEQ {name} \\* ARABIC </w:instrText></w:r>'
            f'<w:r>{rpr}<w:fldChar w:fldCharType="separate"/></w:r>'
            f'<w:r>{rpr_np}<w:t>1</w:t></w:r>'
            f'<w:r>{rpr}<w:fldChar w:fldCharType="end"/></w:r>')


class Cursor:
    """Inserts elements one after another, starting after `anchor`."""

    def __init__(self, doc, anchor):
        self.doc = doc
        self.at = anchor if not hasattr(anchor, "_p") else anchor._p

    def _put(self, el):
        self.at.addnext(el)
        self.at = el
        return el

    def move(self, el):
        """Move an existing element (paragraph or table) to the cursor."""
        el = el._p if hasattr(el, "_p") else (el._tbl if hasattr(el, "_tbl") else el)
        el.getparent().remove(el)
        return self._put(el)

    def xml(self, s):
        return self._put(parse_xml(s))

    def h1(self, text):
        return self.xml(f'<w:p {W}><w:pPr><w:pStyle w:val="Heading1"/><w:pageBreakBefore/>'
                        f'<w:numPr><w:ilvl w:val="0"/><w:numId w:val="10"/></w:numPr><w:jc w:val="center"/></w:pPr>'
                        f'{_runs(text)}</w:p>')

    def h2(self, text):
        return self.xml(f'<w:p {W}><w:pPr><w:pStyle w:val="Heading2"/>'
                        f'<w:numPr><w:ilvl w:val="1"/><w:numId w:val="10"/></w:numPr></w:pPr>{_runs(text)}</w:p>')

    def h3(self, text):
        return self.xml(f'<w:p {W}><w:pPr><w:pStyle w:val="Heading3"/>'
                        f'<w:numPr><w:ilvl w:val="2"/><w:numId w:val="10"/></w:numPr></w:pPr>{_runs(text)}</w:p>')

    def p(self, text, style=None):
        ppr = f'<w:pPr><w:pStyle w:val="{style}"/></w:pPr>' if style else ""
        return self.xml(f'<w:p {W}>{ppr}{_runs(text)}</w:p>')

    def small(self, text):
        return self.p(text, "ReportSmall")

    def code(self, lines):
        runs = []
        for i, line in enumerate(lines):
            br = "<w:br/>" if i else ""
            runs.append(f'<w:r>{br}<w:t xml:space="preserve">{escape(line)}</w:t></w:r>')
        return self.xml(f'<w:p {W}><w:pPr><w:pStyle w:val="ReportCode"/></w:pPr>{"".join(runs)}</w:p>')

    def label(self, text):
        """Table title: 'Bảng N. text' with SEQ Bang, as in the original."""
        return self.xml(f'<w:p {W}><w:pPr><w:pStyle w:val="ReportLabel"/><w:keepNext/><w:jc w:val="center"/>'
                        f'<w:rPr><w:sz w:val="28"/><w:szCs w:val="28"/></w:rPr></w:pPr>'
                        f'{_runs("Bảng ", size=28)}{_seq("Bang", 28)}{_runs(". " + text, size=28)}</w:p>')

    def plain_label(self, text):
        return self.xml(f'<w:p {W}><w:pPr><w:pStyle w:val="ReportLabel"/><w:keepNext/></w:pPr>{_runs(text)}</w:p>')

    def table(self, headers, rows, widths, title=None):
        if title:
            self.label(title)
        total = sum(widths)
        widths = [round(w * TABLE_W / total) for w in widths]
        grid = "".join(f'<w:gridCol w:w="{w}"/>' for w in widths)

        def row(cells, header=False, fill="FFFFFF"):
            trpr = "<w:trPr><w:cantSplit/>" + ("<w:tblHeader/>" if header else "") + '<w:jc w:val="center"/></w:trPr>'
            tcs = []
            for w, c in zip(widths, cells):
                paras = str(c).split("\n")
                body = "".join(
                    f'<w:p><w:pPr><w:pStyle w:val="ReportTable"/>{"<w:keepNext/>" if header else ""}</w:pPr>{_runs(x, bold=header)}</w:p>'
                    for x in paras)
                tcs.append(f'<w:tc><w:tcPr><w:tcW w:w="{w}" w:type="dxa"/><w:shd w:val="clear" w:color="auto" w:fill="{fill}"/></w:tcPr>{body}</w:tc>')
            return f"<w:tr>{trpr}{''.join(tcs)}</w:tr>"

        body = row(headers, True, "E5EAF0")
        for i, r in enumerate(rows):
            body += row(r, fill="F6F8FB" if i % 2 == 0 else "FFFFFF")
        b = 'w:val="single" w:sz="5" w:space="0" w:color="CBD5DF"'
        xml = (f'<w:tbl {W}><w:tblPr><w:tblW w:w="0" w:type="auto"/><w:jc w:val="center"/>'
               f'<w:tblBorders><w:top {b}/><w:left {b}/><w:bottom {b}/><w:right {b}/><w:insideH {b}/><w:insideV {b}/></w:tblBorders>'
               f'<w:tblLayout w:type="fixed"/><w:tblCellMar><w:top w:w="58" w:type="dxa"/><w:left w:w="105" w:type="dxa"/>'
               f'<w:bottom w:w="58" w:type="dxa"/><w:right w:w="105" w:type="dxa"/></w:tblCellMar>'
               f'<w:tblLook w:val="04A0" w:firstRow="1" w:lastRow="0" w:firstColumn="1" w:lastColumn="0" w:noHBand="0" w:noVBand="1"/>'
               f'</w:tblPr><w:tblGrid>{grid}</w:tblGrid>{body}</w:tbl>')
        t = self.xml(xml)
        # a small gap after the table, like the original layout
        self.xml(f'<w:p {W}><w:pPr><w:spacing w:before="0" w:after="60"/></w:pPr></w:p>')
        return t

    def figure(self, path, caption, width_cm=16.0, max_h_cm=21.0, descr=""):
        if not os.path.exists(path):
            self.p(f"[Chèn hình: {os.path.basename(path)}]")
        else:
            from PIL import Image
            with Image.open(path) as im:
                w, h = im.size
            width = min(width_cm, max_h_cm * w / h)
            # Build the picture with python-docx, then move its paragraph here.
            par = self.doc.add_paragraph(style="Report Figure")
            par.add_run().add_picture(path, width=Cm(width))
            if descr:
                for d in par._p.iter(qn("wp:docPr")):
                    d.set("descr", descr)
            par.paragraph_format.keep_with_next = True
            self.move(par)
        return self.xml(f'<w:p {W}><w:pPr><w:pStyle w:val="Caption"/></w:pPr>'
                        f'{_runs("Hình ")}{_seq("Hinh")}{_runs(". " + caption)}</w:p>')


def find(doc, start, style=None):
    hits = [p for p in doc.paragraphs if p.text.strip().startswith(start) and (style is None or p.style.name == style)]
    if len(hits) != 1:
        raise ValueError(f"{len(hits)} paragraphs start with {start!r}")
    return hits[0]


def set_text(par, text):
    """Replace a paragraph's text but keep its paragraph properties and first run format."""
    runs = par.runs
    rpr = copy.deepcopy(runs[0]._r.rPr) if runs and runs[0]._r.rPr is not None else None
    for r in list(par._p):
        if r.tag in (qn("w:r"), qn("w:hyperlink")):
            par._p.remove(r)
    for chunk in parse_xml(f'<w:p {W}>{_runs(text)}</w:p>'):
        if rpr is not None and chunk.find(qn("w:rPr")) is None:
            chunk.insert(0, copy.deepcopy(rpr))
        par._p.append(chunk)


def set_cell(cell, text):
    p = cell.paragraphs[0]
    set_text(p, text)
    for extra in cell.paragraphs[1:]:
        extra._p.getparent().remove(extra._p)


def add_row(table, cells):
    """Copy the last row's formatting and fill it with new text."""
    last = table.rows[-1]._tr
    new = copy.deepcopy(last)
    last.addnext(new)
    from docx.table import _Row
    row = _Row(new, table)
    for c, t in zip(row.cells, cells):
        set_cell(c, t)
    # keep the zebra striping
    n = len(table.rows) - 1
    fill = "F6F8FB" if n % 2 == 1 else "FFFFFF"
    for shd in new.iter(qn("w:shd")):
        shd.set(qn("w:fill"), fill)
    return row


def fix_heading3(doc):
    """Give level 3 of the heading list (numId 10) the number 4.6.1 and make the
    Heading 3 style match Heading 2 (body font, no theme font, left aligned)."""
    numbering = doc.part.numbering_part.element
    num = next(n for n in numbering.findall(qn("w:num")) if n.get(qn("w:numId")) == "10")
    aid = num.find(qn("w:abstractNumId")).get(qn("w:val"))
    absn = next(a for a in numbering.findall(qn("w:abstractNum")) if a.get(qn("w:abstractNumId")) == aid)
    lvl = next(l for l in absn.findall(qn("w:lvl")) if l.get(qn("w:ilvl")) == "2")
    for child in list(lvl):
        lvl.remove(child)
    for xml in ('<w:start w:val="1"/>', '<w:numFmt w:val="decimal"/>', '<w:suff w:val="space"/>',
                '<w:lvlText w:val="%1.%2.%3."/>', '<w:lvlJc w:val="left"/>'):
        lvl.append(parse_xml(xml.replace("/>", f" {W}/>", 1)))
    st = doc.styles["Heading 3"].element
    ppr, rpr = st.find(qn("w:pPr")), st.find(qn("w:rPr"))
    for tag in ("w:rFonts", "w:sz", "w:szCs", "w:i", "w:iCs", "w:color"):
        for el in rpr.findall(qn(tag)):
            rpr.remove(el)
    rpr.append(parse_xml(f'<w:sz {W} w:val="28"/>'))
    rpr.append(parse_xml(f'<w:szCs {W} w:val="28"/>'))
    for tag in ("w:spacing", "w:ind", "w:jc"):
        for el in ppr.findall(qn(tag)):
            ppr.remove(el)
    # schema order in pPr: keepNext, keepLines, ..., spacing, ind, ..., jc, outlineLvl
    out = ppr.find(qn("w:outlineLvl"))
    for xml in (f'<w:spacing {W} w:before="120" w:after="60" w:line="269" w:lineRule="auto"/>',
                f'<w:ind {W} w:firstLine="0"/>', f'<w:jc {W} w:val="left"/>'):
        out.addprevious(parse_xml(xml))
