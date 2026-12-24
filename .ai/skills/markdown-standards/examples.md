# Markdown examples

**Good:**

````markdown
# Document Title

## Section Heading

Content with **bold text** and _italics_.

### Subsection

Here is a list with proper spacing:

- First item
- Second item

Here is a properly numbered ordered list:

1. First step
2. Second step
3. Third step

| Name |  Type  | Description |
| :--- | :----: | ----------: |
| id   | number | Primary key |
| name | string | User's name |

Code example with language specified:

```typescript
function example(): void {
  console.log("Hello, Universe!");
}
```

Valid internal link: [See examples](#examples)
````

**Bad:**

````markdown
# Incorrect Heading:
content without proper spacing

### Another heading!
- List without spacing
- Second item

4. Starting with wrong number
5. Continuing incorrectly

|| No | spacing | around ||

```
function withoutLanguageSpecified() {}
```

<a href="#nonexistent">Broken link</a>
````
