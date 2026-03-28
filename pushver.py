import subprocess

def run(text):
    print("running: " + text)
    subprocess.call(text, shell=True)

with open('nextver.txt', 'r') as file:
    file_content = file.read()
#print(file_content)

run("git pull github master")
run("git tag " + file_content)
run("git push github")
run("git push github --tags")

(major,minor,sub)=file_content.split(".")
sub = str(int(sub)+1)

#print("next:",major,minor,sub)

new = major + '.' + minor + '.' + sub
#print(new)
with open('nextver.txt', 'w') as file:
    file.write(new)
