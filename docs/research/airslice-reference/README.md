# AirSlice engineering reference

This is the permanent handbook produced by the AirSlice overhaul mandate
(research → design system → implementation → verification). It documents how
the product is built and why, so future sessions change the product without
unmaking it.

- Read `INDEX.md` first — it routes every task to the 2–4 documents that matter.
- Environment/tooling restore: `docs/SESSION-STATE.md`.
- Audit and overhaul records: `docs/engineering/`.

## Scope of the source material

Five Hugging Face datasets were examined on 2027-01-02 (reports in
`datasets/`). One of them (`ff856/HCA-UI-Dataset`, 6.4 GB) could not be
downloaded under the sandbox storage policy; its card and structure were
studied and **principles only** were adopted, as documented. The others were
probed live via the datasets-server and real samples were dumped and read.

## The one-paragraph summary

AirSlice is one product, three native surfaces. The guest web client is the
design-system reference (Apple-HIG-derived dark theme, iOS system colors,
spring motion, frosted-glass surfaces); the Windows app was rebuilt 1:1 on
it in egui, and Android follows the same semantics in Compose. Motion
communicates state, every control carries its full state set, every error
names a cause and a recovery path, streaming stays byte-range and
memory-flat, and nothing ships without being looked at in its rendered form.
