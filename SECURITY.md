# Security policy

## Supported versions

| Version                      | Supported                                     |
|------------------------------|-----------------------------------------------|
| the latest 2.x minor version | yes: fixes, including security fixes          |
| older 2.x versions           | no: upgrade to the latest 2.x version         |
| 1.x                          | no                                            |

The Java versions the cloner supports and their restrictions are listed in
[Java versions](https://sugar-cubes.github.io/sugar-cubes-cloner/java-versions/).

## Reporting a vulnerability

Report a vulnerability privately: on GitHub, open the tab **Security** of the repository and choose **Report a
vulnerability**. Do not open a public issue for it. A fix is released as a patch of the latest minor version, the
advisory is published with it.

## What to know about cloning and security

- **The cloner reads and writes private state.** It copies objects by their fields, by reflection, `Unsafe` or
  `ReflectionFactory`, and opens closed packages of the JDK to itself (see
  [Toolsets](https://sugar-cubes.github.io/sugar-cubes-cloner/toolsets/)). It is a tool of the application, not a
  sandbox: do not let untrusted code configure the cloners of the application (copiers, actions, policies).
- **A clone has everything the original had**, also passwords, keys and tokens kept in fields. A clone is not a way
  to strip data: map the object to a DTO instead.
- **Cloning runs little code of the copied classes**, unlike deserialization: no constructors and no `readObject()`.
  It does run `hashCode()` and `equals()` of the keys of hash containers it rebuilds, `clear()`, `put()` and `add()`
  of a subclass of a hash table which it rebuilds, the canonical constructors of records and of capturing lambdas,
  the accessors of records whose fields it cannot read, the copy constructors added by the build tools, `clone()` of
  some JDK classes and the copiers you configure.
