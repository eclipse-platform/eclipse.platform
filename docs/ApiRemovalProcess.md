# API removal process

See [Eclipse Project Deprecation Policy](Eclipse_API_Central_Deprecation_Policy.md) for more information.

To mark an API Java program element for removal:
- Annotate it with `@Deprecated(forRemoval = true)` (see example below).
  - Optionally add the `@deprecated` Javadoc to explain migration paths and the rational.
  - An extra entry in the [Removals document](https://help.eclipse.org/latest/index.jsp?topic=%2Forg.eclipse.platform.doc.isv%2Fporting%2Fremovals.html) is not necessary anymore.
- If appropriate, add the `@noextend`, `@noreference` and `@noinstantiate` Javadoc annotation to the element

Project lead approval for planned API removal is required, either via the pull request or via the mailing list.
After 2 years of announced deletion (i.e. deprecation for removal), the API may be removed.

The eventual removal of an API must be noted in the [New and Noteworthy section](https://github.com/eclipse-platform/www.eclipse.org-eclipse/tree/master/news) of the corresponding project for the affected release.
When marking significant API elements for removal, a corresponding N&N entry is recommended.
In both cases the note should name the affected API explicitly and should explain the rational and migration paths for existing consumers.

Note:
- The project's leadership may decide to back out of an API removal
- In general, removing a deprecated API does NOT cause the increase of the major version segment.
- The deprecation period can be extended deliberately if the adoption of the deprecated element is known to be still high.
- Tests and test utilities are not considered API and can be changed and deleted at any time.

The generated Javadoc contains a detailed list of [elements deprecated for removal](https://help.eclipse.org/latest/index.jsp?topic=%2Forg.eclipse.platform.doc.isv%2Freference%2Fapi%2Fdeprecated-list.html&anchor=forRemoval),
which is also linked to in the [Removals document](https://help.eclipse.org/latest/index.jsp?topic=%2Forg.eclipse.platform.doc.isv%2Fporting%2Fremovals.html).

### Deprecation example

```java
* XXX
 * @noreference
 * @noextend
 * @noimplement
 * @deprecated This (class/method/field) is bad because of XYZ. Instead use {@link #aBetterMethod()}.
 */
@Deprecated(forRemoval = true, since = "4.10 (2027-03, removal in 2029-03 or later)")
```
If possible, make sure the note of the `@deprecated` Javadoc tag is written in a way that JDT's Source fixing clean-up to [replace deprecated method calls](https://eclipse.dev/eclipse/news/news.html?file=4.30/jdt.html#deprecated-cleanup) can fix callers automatically.
The `@Deprecated` annotation's `since` field should include the current bundle-version and the current Simultaneous release name plus the SimRel of the expected removal (two years later).
