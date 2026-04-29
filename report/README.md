# Technical report

The [PDF](elsarticle-template-harv.pdf) is ready to read. The LaTeX sources, bibliography, figures and editable PlantUML diagrams are in the latex/ directory. Use a TeX distribution with latexmk and BibTeX and run these commands from the report directory.

```sh
cd latex
latexmk -pdf -interaction=nonstopmode -halt-on-error -outdir=.. elsarticle-template-harv.tex
```

The included figure PDFs let you build the report without regenerating the diagrams.