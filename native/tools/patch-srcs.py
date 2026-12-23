import sys
p = sys.argv[1]
s = open(p).read()
anchor = "SRCS=" + chr(92) + chr(10)
i = s.index(anchor) + len(anchor)
s = s[:i] + "  ../../../../C/PeaZipTlsAlign.c " + chr(92) + chr(10) + s[i:]
open(p, "w").write(s)
