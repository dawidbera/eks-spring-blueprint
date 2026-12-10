Output docs/assets/demo.gif

Require make
Require mvn
Require terraform
Require kubectl
Require helm

Set Shell "bash"
Set FontSize 14
Set Width 1200
Set Height 720
Set Padding 20
Set TypingSpeed 35ms

Type "make test"
Enter
Sleep 8s

Type "make tf-validate"
Enter
Sleep 4s

Type "make k8s-validate"
Enter
Sleep 5s

Type "kubectl kustomize k8s/base | grep -E '^(kind:|  name:|  ingressClassName:)'"
Enter
Sleep 3s
