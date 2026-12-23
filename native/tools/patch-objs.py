import sys
p = sys.argv[1]
s = open(p).read()
anchor = "OBJS=" + chr(92) + chr(10)
i = s.index(anchor) + len(anchor)
s = s[:i] + "  ../../../../C/PeaZipTlsAlign.o " + chr(92) + chr(10) + s[i:]
open(p, "w").write(s)
