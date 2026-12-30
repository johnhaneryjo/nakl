package app.nakl;
interface IShell {
  String run(in String[] cmd) = 1;
  void destroy() = 16777114;
}
