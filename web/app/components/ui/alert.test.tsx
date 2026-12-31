import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Alert, AlertDescription } from "./alert";

describe("Alert", () => {
  it("puts bare text in the wide column when there is no icon", () => {
    render(<Alert variant="destructive">Something went wrong</Alert>);
    expect(screen.getByText("Something went wrong")).toHaveClass("col-start-2");
  });

  it("leaves element children as direct grid items", () => {
    render(
      <Alert>
        <svg aria-hidden="true" />
        <AlertDescription>Saved</AlertDescription>
      </Alert>
    );
    expect(screen.getByText("Saved").parentElement).toBe(screen.getByRole("alert"));
  });
});
