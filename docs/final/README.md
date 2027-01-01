# HostelBite submission materials

Start with `HostelBite.docx` and complete the cover fields for your institution.
After editing, export the personalised copy to PDF. The included `HostelBite.pdf`
is the original 26-page version. Screenshots show isolated demonstration data.
Open `figures/` for full-resolution diagrams.

* [Installation, backup and rollback](deployment.md)
* [Verification results](results.md)
* [Viva and guided demonstration](viva.md)

## Rebuilding the documents

Run the Chrome-enabled `verify` command in the repository README. Use a clean
test report directory. From the repository root install Python 3 with
`python-docx==1.2.0` and Pillow, plus Node packages `@viz-js/viz@3.32.0`
and `playwright-core@1.66.1` in a separate tooling directory. Set `NODE_PATH`
to its `node_modules` and install Chrome. Run:

```text
node docs/final/diagrams.cjs
python docs/final/report.py
node docs/final/print.cjs
```

The report uses the latest test XML, browser timings and screenshots. These
commands regenerate the supplied report files, so keep personalised copies
under separate names. The diagram renderer reads the database schema for
foreign keys. No live database credentials are needed for document generation.
