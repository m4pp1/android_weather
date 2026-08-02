import sys, subprocess, re, os

remoteBranch = "github" # in most cases you probably want 'origin' instead
debug = False
checkLocalChanges = True # generally want this True (except when debugging this script)

def run(text):
    print("running: " + text)
    if debug == False:
        # will throw on non-zero error code
        subprocess.check_call(text, shell=True)

if checkLocalChanges:
    # check no unstaged changes
    results = subprocess.run("git diff --staged --name-only", capture_output = True)
    if len(results.stderr) or len(results.stdout):
        print("checking staged changes produced output:")
        print("stderr:\n" + results.stderr.decode("utf-8"))
        print("stdout:\n" + results.stdout.decode("utf-8"))
        sys.exit("ABORT: git diff implies you may still have local changes")
    
    # check no uncommited changes
    results = subprocess.run("git diff --name-only", capture_output = True)
    if len(results.stderr) or len(results.stdout):
        print("checking unstaged changes produced output:")
        print("stderr:\n" + results.stderr.decode("utf-8"))
        print("stdout:\n" + results.stdout.decode("utf-8"))
        if debug:
            print("IGNORING UNSTAGED CHANGES")
        else:
            sys.exit("ABORT: git diff implies you may still have local changes")

# pull
run("git pull " + remoteBranch + " main")

# read old version
with open('version.txt', 'r') as file:
    file_content = file.read()
print(file_content)

# parse it
(major,minor,sub)=file_content.split(".")
sub = str(int(sub)+1)

# increase it
new = major + '.' + minor + '.' + sub
#print(new)

# form clean lastTag
lastTag = re.split(' |\n|\r', file_content)[0]
print("last tag: [" + lastTag + "]")

# build commit commitMsg
# - first line
commitMsg = "increase version to " + new + "\n\n"

args = sys.argv[1:]
if len(args):
    for arg in args:
       commitMsg += arg
    commitMsg += "\n\n"

# - summary changes since last tag
results = subprocess.run("git log " +lastTag + "..HEAD --pretty=format:%s", capture_output = True)
if len(results.stderr):
    sys.exit("ABORT: failed getting changes since last commit\n" + results.stderr.decode("utf-8"))
if len(results.stdout):
    commitMsg += "change summary:\n"
    #commitMsg += results.stdout.decode("utf-8") + "\n\n"
    output = results.stdout.decode("utf-8")
    lines = output.splitlines()
    for line in lines:
        commitMsg += "- " + line + "\n"
    commitMsg += "\n"

# - detail changes since last tag
results = subprocess.run("git log " +lastTag + "..HEAD", capture_output = True)
if len(results.stderr):
    sys.exit("ABORT: failed getting changes since last commit\n" + results.stderr.decode("utf-8"))
if len(results.stdout):
    commitMsg += "change detail:\n"
    commitMsg += results.stdout.decode("utf-8")
print("commit message:\n" + commitMsg)

#sys.exit() # uncomment when debugging commit message

# only write back if not in debug mode
if debug == False:
    with open('version.txt', 'w') as file:
        file.write(new)

# create a commit with the version increase
run("git add version.txt")
with open('changes.txt', 'w') as file:
    file.write(commitMsg)
run("git commit -F changes.txt")
os.remove("changes.txt")

# tag the new version
run("git tag " + new)

# push to github
run("git push " + remoteBranch)
run("git push " + remoteBranch + " --tags")
