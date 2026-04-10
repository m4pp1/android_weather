import sys, subprocess

remoteBranch = "github" # in most cases you probably want 'origin' instead
debug = False

def run(text):
    print("running: " + text)
    if debug == False:
        # will throw on non-zero error code
        subprocess.check_call(text, shell=True)

# check no uncommited changes
results = subprocess.run("git diff --staged --name-only", capture_output = True)
if len(results.stderr) or len(results.stdout):
    print("stderr:\n" + results.stderr.decode("utf-8"))
    print("stdout:\n" + results.stdout.decode("utf-8"))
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

# only write back if not in debug mode
if debug == False:
    with open('version.txt', 'w') as file:
        file.write(new)

# create a commit with the version increase
run("git add version.txt")
run("git commit -m \"increase version to " + new + "\"")

# tag the new version
run("git tag " + new)

# push to github
run("git push " + remoteBranch)
run("git push " + remoteBranch + " --tags")
