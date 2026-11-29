# API removal process

See [Eclipse Project Deprecation Policy](Eclipse_API_Central_Deprecation_Policy.md) for more information.

To mark an API Java program element for removal:
- Annotate it with `@Deprecated(forRemoval = true)` (see example below).
  - Optionally add the `@deprecated` Javadoc to explain migration paths and the rational.
  - An extra entry in the [Removals document](https://help.eclipse.org/latest/index.jsp?topic=%2Forg.eclipse.platform.doc.isv%2Fporting%2Fremovals.html) is not necessary anymore.
- If appropriate, add the `@noextend`, `@noreference` and `@noinstantiate` Javadoc annotation to the element

PMC approval for planned API removal is required, either via the pull request or via the mailing list.
After 2 years of announced deletion (i.e. deprecation for removal), the API may be removed.

The eventual removal of an API must be noted in the [New and Noteworthy section](https://github.com/eclipse-platform/www.eclipse.org-eclipse/tree/master/news) of the corresponding project for the affected release.
When marking significant API elements for removal, a corresponding N&N entry is recommended.
In both cases the note should name the affected API explicitly and should explain the rational and migration paths for existing consumers.

Note:
- The PMC may decide to back out of an API removal
- In general, removing a deprecated API does NOT cause the increase of the major version segment.
- Tests and test utilities are not considered API and can be changed and deleted at any time.

The generated Javadoc contains a detailed list of [elements deprecated for removal](https://help.eclipse.org/latest/index.jsp?topic=%2Forg.eclipse.platform.doc.isv%2Freference%2Fapi%2Fdeprecated-list.html&anchor=forRemoval),
which is also linked to in the [Removals document](https://help.eclipse.org/latest/index.jsp?topic=%2Forg.eclipse.platform.doc.isv%2Fporting%2Fremovals.html).

### Deprecation example

```java
* XXX
 * @noreference
 * @noextend
 * @noimplement
 * @deprecated This XXX (class/method/field) will be removed in a future release. Use XXX instead.
 */
@Deprecated(forRemoval = true, since = "2025-06")
```
