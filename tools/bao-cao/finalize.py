"""Update TOC, figure list and SEQ numbers in a separate Word instance; save; export PDF."""
import sys, os, win32com.client as wc
src = os.path.abspath(sys.argv[1]); pdf = os.path.abspath(sys.argv[2]) if len(sys.argv) > 2 else None
w = wc.DispatchEx("Word.Application"); w.Visible = False; w.DisplayAlerts = 0
try:
    d = w.Documents.Open(src, AddToRecentFiles=False)
    for _ in range(2):
        d.Fields.Update()
        for t in d.TablesOfContents: t.Update()
        for t in d.TablesOfFigures: t.Update()
    d.Save()
    print("pages", d.ComputeStatistics(2))
    if pdf: d.ExportAsFixedFormat(pdf, 17)
    d.Close(0)
finally:
    w.Quit()
