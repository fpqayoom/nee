#!/usr/bin/env python3
"""Builds assets/wordlists/<lang>.txt (and <lang>_bigrams.txt for English)
for the bundled suggestion/autocorrect word list.

Usage: gen_wordlist.py HUNSPELL_DIC HUNSPELL_AFF OUT_DIR [lang]

Output format, one entry per line, sorted by UTF-8 bytes:
    word<TAB>frequency      (frequency is 0..15, 15 = very common)
Lines starting with '#' are comments. The first comment line holds the
language tag.
"""
import re, sys, os

COMMON = """
the be to of and a in that have i it for not on with he as you do at this but his by from they we say her she or an
will my one all would there their what so up out if about who get which go me when make can like time no just him
know take people into year your good some could them see other than then now look only come its over think also back
after use two how our work first well way even new want because any these give day most us is are was were been has
had did said made went got am said where much too very still such here many through down should call world life
long great little own old right big high different small large next early young important few public bad same able
off again place against between never under last might while hand part child eye woman place week case point
government company number group problem fact home water room mother area money story month lot book night business
issue side kind head house service friend father power hour game line end member law car city community name president
team minute idea kid body information school face door health person art war history party result change morning
reason research girl guy moment air teacher force education foot boy age policy music student country family
yes okay hello hi thanks thank please sorry love need feel try leave put mean keep let begin seem help talk turn
start show hear play run move live believe hold bring happen write provide sit stand lose pay meet include continue
set learn lead understand watch follow stop create speak read allow add spend grow open walk win offer remember
consider appear buy wait serve die send expect build stay fall cut reach kill remain suggest raise pass sell require
report decide pull return explain hope develop carry break receive agree support hit produce eat cover catch draw
choose cause point listen realize place close involve increase thought almost enough both another every each
always often sometimes today tomorrow yesterday tonight really actually maybe probably already together away
before during without within across around behind beyond until since though although however whether either
something nothing everything anything someone everyone anyone nobody everybody somebody
am pm monday tuesday wednesday thursday friday saturday sunday january february march april may june july august
september october november december
phone message email text call video photo picture music movie food drink coffee tea lunch dinner breakfast
birthday weekend holiday party dinner meeting office work job boss money bank price free
good great nice fine best better worse worst happy sad angry tired busy ready sure true false wrong right
what when where why how who which whose whom
because which would could should shall might must
going gonna wanna gotta doing being having
don't doesn't didn't can't won't wouldn't couldn't shouldn't isn't aren't wasn't weren't haven't hasn't hadn't
i'm i'll i've i'd you're you'll you've you'd he's she's it's we're we'll we've they're they'll they've that's
there's here's what's let's who's how's where's
""".split()

BIGRAMS = """
i am|i have|i will|i would|i was|i do|i can|i think|i know|i want|i need|i love|i'm|i'll|i've|i'd|i just|i don't
thank you|thanks for|thanks so|thanks a
how are|how is|how do|how about|how was|how much|how many|how long
what is|what are|what do|what time|what about|what happened|what's
see you|see the|see if|see how
i love you|love you|love it|love to
good morning|good night|good luck|good to|good evening|good afternoon|good job|good idea|good day
let me|let us|let's|let you
on the|in the|at the|to the|of the|for the|with the|from the|by the|and the|is the|it is|it was|it's
going to|want to|need to|have to|has to|had to|used to|able to|trying to|supposed to|looking forward|looking for
do you|do not|do it|do the|did you|did not|does it|does the
are you|are we|are they|are there|are not
can you|can i|can we|can not|can be
could you|could be|could not|could have
would you|would be|would like|would have|would love
will be|will you|will not|will see|will do
should be|should have|should we|should i
as soon|as well|as a|as the|as long|as much
a lot|a little|a few|a bit|a good|a great|a new|a very
of course|of the|of my|of this
see you later|talk to|talk soon|talk later|get back|get it|get the|get a
you are|you can|you will|you have|you know|you want|you need|you should|you too|you guys|you're welcome
we are|we can|we will|we have|we need|we should|we were|we could
they are|they will|they have|they were|they can
he is|he was|he has|he will|she is|she was|she has|she will
this is|this one|this time|this week|this weekend|this morning|this afternoon|this evening
that is|that was|that would|that's|that one|that time
there is|there are|there was|there were|there will
please let|please send|please note|please call|please help|please confirm
sorry for|sorry about|sorry to|sorry i
talk to you|speak to|speak with|get in|get out|get up|get back to
right now|right away|right here|right there
no problem|no worries|no way|no one|no idea|not sure|not yet|not really|not now|not a|not the|not going|not too
yes please|yes i|yes it|yes we
happy birthday|happy new|happy to|happy with
new year|new york|next week|next month|next year|next time|next day|last week|last night|last year|last time
every day|every time|every week|every one|each other|each day
in a|in my|in your|in this|in order|in fact|in case|in time|in front|in touch
at least|at all|at home|at work|at night|at once|at the end|at this
to be|to do|to go|to get|to see|to make|to have|to take|to know|to say|to me|to you|to us|to him|to her|to them
for you|for me|for a|for your|for my|for this|for that|for now|for sure|for example
with you|with me|with a|with us|with them|with my|with your
if you|if i|if we|if it|if they|if there|if not|if so
when you|when i|when we|when it|when they|when is|when will|when are|when do|when did
where are|where is|where do|where did|where can|where's
who is|who are|who was|who did|who can
why are|why is|why do|why did|why not|why would|why don't
let me know|let me see|let me think|let me check|let me know if
call me|call you|call back|call him|call her
tell me|tell you|tell him|tell her|tell them
give me|give you|give it|give him|give her
take care|take a|take the|take it|take me|take you
make sure|make it|make a|make the|make sense|make me|make you
come on|come here|come back|come to|come with|come over|come in
go to|go back|go home|go out|go on|go ahead|go with|go for
good|great|nice|well|very|really|so|too|just
""".replace("\n", "|").split("|")

def load_aff(path):
    rules = {}  # flag -> (kind, cross, [(strip, add, cond_regex)])
    lines = open(path, encoding="utf-8").read().splitlines()
    i = 0
    while i < len(lines):
        p = lines[i].split()
        if len(p) >= 4 and p[0] in ("SFX", "PFX") and p[3].isdigit():
            kind, flag, cross, n = p[0], p[1], p[2] == "Y", int(p[3])
            ents = []
            for j in range(n):
                q = lines[i + 1 + j].split()
                strip = "" if q[2] == "0" else q[2]
                add = q[3].split("/")[0]
                add = "" if add == "0" else add
                cond = q[4] if len(q) > 4 else "."
                rx = re.compile((cond + "$") if kind == "SFX" else ("^" + cond))
                ents.append((strip, add, rx))
            rules[flag] = (kind, cross, ents)
            i += n + 1
        else:
            i += 1
    return rules

def apply(word, rule):
    kind, cross, ents = rule
    out = []
    for strip, add, rx in ents:
        if not rx.search(word):
            continue
        if kind == "SFX":
            if strip and not word.endswith(strip):
                continue
            out.append(word[: len(word) - len(strip)] + add)
        else:
            if strip and not word.startswith(strip):
                continue
            out.append(add + word[len(strip):])
    return out

OK = re.compile(r"^[a-z']{1,18}$")

def main():
    dic, aff, out_dir = sys.argv[1:4]
    lang = sys.argv[4] if len(sys.argv) > 4 else "en"
    rules = load_aff(aff)
    common_rank = {}
    for w in COMMON:
        common_rank.setdefault(w, len(common_rank))
    words = {}
    def tier(rank):
        if rank < 60: return 15
        if rank < 160: return 14
        if rank < 320: return 13
        if rank < 520: return 12
        return 11
    def base_freq(w):
        if w in common_rank: return tier(common_rank[w])
        n = len(w)
        return max(1, 5 - max(0, n - 3))  # short words are more likely
    lines = open(dic, encoding="utf-8").read().splitlines()[1:]
    for ln in lines:
        if not ln or ln[0].isupper() or ln[0].isdigit():
            continue
        w, _, flags = ln.partition("/")
        flags = flags.split()[0] if flags else ""
        if not OK.match(w):
            continue
        bf = base_freq(w)
        words[w] = max(words.get(w, 0), bf)
        suffix_forms = []
        for f in flags:
            r = rules.get(f)
            if not r or r[0] != "SFX":
                continue
            for d in apply(w, r):
                if OK.match(d):
                    if d.endswith("'s") and w not in common_rank:
                        continue  # possessives of rare words only add noise
                    words[d] = max(words.get(d, 0), max(1, min(bf - 3, 9)) if w in common_rank else max(0, bf - 2))
                    suffix_forms.append((d, r[1]))
        # prefixes (re-, un-) are rare: give low frequency
        for f in flags:
            r = rules.get(f)
            if r and r[0] == "PFX":
                for d in apply(w, r):
                    if OK.match(d):
                        words[d] = max(words.get(d, 0), 1)
    for w, rk in common_rank.items():
        if OK.match(w):
            words[w] = max(words.get(w, 0), tier(rk))
    os.makedirs(out_dir, exist_ok=True)
    path = os.path.join(out_dir, lang + ".txt")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("# lang=%s words=%d freq=0..15 (generated by tools/gen_wordlist.py)\n" % (lang, len(words)))
        for w in sorted(words, key=lambda s: s.encode("utf-8")):
            f.write("%s\t%d\n" % (w, words[w]))
    print(path, len(words))
    if lang == "en":
        seen = []
        for b in BIGRAMS:
            b = b.strip()
            if b.count(" ") == 1 and b not in seen:
                seen.append(b)
        with open(os.path.join(out_dir, "en_bigrams.txt"), "w", encoding="utf-8", newline="\n") as f:
            f.write("# prev next (seed next-word predictions, most likely first per prev)\n")
            for b in seen:
                a, _, rest = b.partition(" ")
                f.write("%s\t%s\n" % (a, rest))
        print("bigrams", len(seen))

main()
