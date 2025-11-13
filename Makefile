DIR = .
SRCS = $(wildcard $(DIR)/*.java)
OBJS = $(SRCS:.java=.class)

# The default goal is "all", which calls "compile".
all: compile

# "compile" will produce .class files AND create the 'P2' script
compile: $(OBJS) P2

# Suffix rule for building .class from .java
.SUFFIXES: .java .class
.java.class:
	javac $<

# Our script target; depends on compiled .class files
P2: $(OBJS)
	echo '#!/bin/bash' > P2
	echo 'java Server "$$@"' >> P2
	chmod +x P2

# Clean up
clean:
	rm -f *.class P2
