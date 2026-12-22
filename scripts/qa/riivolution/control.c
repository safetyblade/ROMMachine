// Diagnostic only. ASCII is equivalent for this particular fixture. Never ship
// this.
extern void *dlsym(void *, const char *);
extern int strcmp(const char *, const char *);
extern int dprintf(int, const char *, ...);
void *iconv_open(const char *to, const char *from) {
  void *(*next)(const char *, const char *) = dlsym((void *)-1, "iconv_open");
  dprintf(2, "ASCII-only control %s <- %s\n", to, from);
  return next(!strcmp(to, "SJIS") ? "ASCII" : to,
              !strcmp(from, "SJIS") ? "ASCII" : from);
}
